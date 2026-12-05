package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.DownloadHistoryEntity
import com.example.data.HistoryRepository
import com.example.data.SettingsRepository
import com.example.model.AcquisitionFailure
import com.example.model.AcquisitionMethod
import com.example.model.ActiveJobUiState
import com.example.model.ConversionOverrides
import com.example.model.DuplicatePolicy
import com.example.model.FailureCategory
import com.example.model.OperationState
import com.example.model.QuickPdfSettings
import com.example.model.SavedDocumentResult
import com.example.notification.QuickPdfNotificationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Orchestrates structured-concurrency document conversion jobs with unique operation IDs,
 * explicit lifecycle states (RECEIVED -> VERIFYING -> COMPLETED/FAILED/CANCELLED),
 * atomic Downloads publishing, Official Document Protection, and reliable cleanup.
 */
class ConversionJobManager(
  private val context: Context,
  private val settingsRepository: SettingsRepository,
  private val historyRepository: HistoryRepository,
  private val tempFileManager: TemporaryFileManager,
  private val acquisitionEngine: DocumentAcquisitionEngine,
  private val duplicateDetector: DuplicateDetector,
  private val storageManager: DownloadStorageManager,
  private val notificationManager: QuickPdfNotificationManager,
) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<String, Job>()

  private val _activeJobState = MutableStateFlow<ActiveJobUiState?>(null)
  val activeJobState: StateFlow<ActiveJobUiState?> = _activeJobState.asStateFlow()

  fun cancelJob(jobId: String) {
    activeJobs.remove(jobId)?.cancel()
    notificationManager.cancelProgress(jobId)
    val current = _activeJobState.value
    if (current?.jobId == jobId) {
      _activeJobState.value = current.copy(
        state = OperationState.CANCELLED,
        statusMessage = "Operation cancelled."
      )
    }
  }

  fun clearActiveJobState() {
    _activeJobState.value = null
  }

  fun startShareIntentJob(
    intent: Intent,
    overrides: ConversionOverrides = ConversionOverrides(),
    allowPlainTextConversion: Boolean = false,
    onCompleted: (SavedDocumentResult) -> Unit = {},
    onFailed: (AcquisitionFailure) -> Unit = {},
  ): String {
    val jobId = UUID.randomUUID().toString()
    val operationDir = tempFileManager.createOperationDir(jobId)

    // Stage incoming content:// streams IMMEDIATELY on caller thread/entry before temp URI permissions expire!
    val stagedPayload = ShareIntentParser.parseAndStage(
      context = context,
      intent = intent,
      operationDir = operationDir,
      tempFileManager = tempFileManager,
    )

    val job = scope.launch {
      try {
        updateState(jobId, OperationState.RECEIVED, "Received shared content…", isFromShare = true)
        val baseSettings = settingsRepository.getCurrentSettings()
        val effectiveSettings = applyOverrides(baseSettings, overrides)
        if (overrides.rememberSettings) {
          settingsRepository.updateSettings { effectiveSettings }
        }

        notificationManager.showProgress(jobId, "Acquiring document…")
        updateState(jobId, OperationState.ACQUIRING, "Acquiring available document…", isFromShare = true)

        val acquired = acquisitionEngine.acquireFromPayload(
          payload = stagedPayload,
          settings = effectiveSettings,
          allowPlainTextConversion = allowPlainTextConversion,
          onStatus = { msg ->
            updateState(jobId, OperationState.ACQUIRING, msg, isFromShare = true)
          }
        )

        when (acquired) {
          is AcquisitionResult.Failed -> {
            notificationManager.cancelProgress(jobId)
            if (effectiveSettings.failureNotificationEnabled) {
              notificationManager.showFailure(acquired.failure.title, acquired.failure.explanation, effectiveSettings)
            }
            _activeJobState.value = ActiveJobUiState(
              jobId = jobId,
              state = OperationState.FAILED,
              statusMessage = acquired.failure.title,
              failure = acquired.failure,
              isFromShareIntent = true,
            )
            withContext(Dispatchers.Main) { onFailed(acquired.failure) }
          }
          is AcquisitionResult.ReadyPdf -> {
            val saved = processAndPublishReadyPdf(
              jobId = jobId,
              operationDir = operationDir,
              readyPdf = acquired,
              settings = effectiveSettings,
              overrides = overrides,
              isFromShare = true,
            )
            withContext(Dispatchers.Main) { onCompleted(saved) }
          }
        }
      } catch (_: CancellationException) {
        notificationManager.cancelProgress(jobId)
        updateState(jobId, OperationState.CANCELLED, "Operation cancelled.", isFromShare = true)
      } catch (e: Exception) {
        notificationManager.cancelProgress(jobId)
        val fail = AcquisitionFailure(
          category = FailureCategory.STORAGE_ERROR,
          title = "Could not save PDF",
          explanation = e.message ?: "Unexpected error while saving document."
        )
        _activeJobState.value = ActiveJobUiState(
          jobId = jobId,
          state = OperationState.FAILED,
          statusMessage = fail.title,
          failure = fail,
          isFromShareIntent = true,
        )
        withContext(Dispatchers.Main) { onFailed(fail) }
      } finally {
        activeJobs.remove(jobId)
        tempFileManager.deleteOperationDir(operationDir)
      }
    }
    activeJobs[jobId] = job
    return jobId
  }

  fun startDirectUrlJob(
    url: String,
    overrides: ConversionOverrides = ConversionOverrides(),
    cookieHeader: String? = null,
    userAgent: String? = null,
    methodOverride: AcquisitionMethod? = null,
    allowImageResponse: Boolean = true,
    onCompleted: (SavedDocumentResult) -> Unit = {},
    onFailed: (AcquisitionFailure) -> Unit = {},
  ): String {
    val jobId = UUID.randomUUID().toString()
    val operationDir = tempFileManager.createOperationDir(jobId)

    val job = scope.launch {
      try {
        val baseSettings = settingsRepository.getCurrentSettings()
        val effectiveSettings = applyOverrides(baseSettings, overrides)
        updateState(jobId, OperationState.ACQUIRING, "Connecting securely via HTTPS…")
        notificationManager.showProgress(jobId, "Downloading PDF…")

        val acquired = acquisitionEngine.acquireFromUrl(
          url = url,
          operationDir = operationDir,
          settings = effectiveSettings,
          cookieHeader = cookieHeader,
          userAgent = userAgent,
          allowImageResponse = allowImageResponse,
          onStatus = { msg -> updateState(jobId, OperationState.ACQUIRING, msg) }
        )

        when (acquired) {
          is AcquisitionResult.Failed -> {
            notificationManager.cancelProgress(jobId)
            if (effectiveSettings.failureNotificationEnabled) {
              notificationManager.showFailure(acquired.failure.title, acquired.failure.explanation, effectiveSettings)
            }
            _activeJobState.value = ActiveJobUiState(
              jobId = jobId,
              state = OperationState.FAILED,
              statusMessage = acquired.failure.title,
              failure = acquired.failure,
            )
            withContext(Dispatchers.Main) { onFailed(acquired.failure) }
          }
          is AcquisitionResult.ReadyPdf -> {
            val adjusted = if (methodOverride != null) acquired.copy(method = methodOverride) else acquired
            val saved = processAndPublishReadyPdf(
              jobId = jobId,
              operationDir = operationDir,
              readyPdf = adjusted,
              settings = effectiveSettings,
              overrides = overrides,
              isFromShare = false,
            )
            withContext(Dispatchers.Main) { onCompleted(saved) }
          }
        }
      } catch (_: CancellationException) {
        notificationManager.cancelProgress(jobId)
        updateState(jobId, OperationState.CANCELLED, "Operation cancelled.")
      } catch (e: Exception) {
        notificationManager.cancelProgress(jobId)
        val fail = AcquisitionFailure(
          category = FailureCategory.STORAGE_ERROR,
          title = "Save failed",
          explanation = e.message ?: "Unable to save document."
        )
        _activeJobState.value = ActiveJobUiState(
          jobId = jobId,
          state = OperationState.FAILED,
          statusMessage = fail.title,
          failure = fail,
        )
        withContext(Dispatchers.Main) { onFailed(fail) }
      } finally {
        activeJobs.remove(jobId)
        tempFileManager.deleteOperationDir(operationDir)
      }
    }
    activeJobs[jobId] = job
    return jobId
  }

  fun startExistingFileConversionJob(
    uri: Uri,
    overrides: ConversionOverrides = ConversionOverrides(),
    onCompleted: (SavedDocumentResult) -> Unit = {},
    onFailed: (AcquisitionFailure) -> Unit = {},
  ): String {
    val syntheticIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, context.contentResolver.getType(uri) ?: "application/pdf")
    }
    return startShareIntentJob(
      intent = syntheticIntent,
      overrides = overrides,
      onCompleted = onCompleted,
      onFailed = onFailed,
    )
  }

  fun startImagesToPdfJob(
    imageUris: List<Uri>,
    desiredFilename: String?,
    overrides: ConversionOverrides = ConversionOverrides(),
    onCompleted: (SavedDocumentResult) -> Unit = {},
    onFailed: (AcquisitionFailure) -> Unit = {},
  ): String {
    val jobId = UUID.randomUUID().toString()
    val operationDir = tempFileManager.createOperationDir(jobId)
    val stagedImages = runCatching {
      ImageToPdfEngine.stageImageUris(context, imageUris, operationDir, tempFileManager)
    }.getOrDefault(emptyList())

    val job = scope.launch {
      try {
        val baseSettings = settingsRepository.getCurrentSettings()
        val effectiveSettings = applyOverrides(baseSettings, overrides)
        if (stagedImages.isEmpty()) {
          val fail = AcquisitionFailure(
            category = FailureCategory.UNSUPPORTED_INPUT,
            title = "No readable images selected",
            explanation = "Select one or more valid images to combine into a PDF."
          )
          _activeJobState.value = ActiveJobUiState(jobId, OperationState.FAILED, fail.title, failure = fail)
          withContext(Dispatchers.Main) { onFailed(fail) }
          return@launch
        }

        updateState(jobId, OperationState.PROCESSING, "Combining ${stagedImages.size} image(s) into PDF…")
        notificationManager.showProgress(jobId, "Combining ${stagedImages.size} images into PDF…")

        val outPdf = tempFileManager.createTempFile(operationDir, "combined_images", ".pdf")
        ImageToPdfEngine.convertImageFilesToPdf(
          imageFiles = stagedImages,
          outputFile = outPdf,
          settings = effectiveSettings,
          onProgress = { cur, total ->
            _activeJobState.value = ActiveJobUiState(
              jobId = jobId,
              state = OperationState.PROCESSING,
              statusMessage = "Adding image $cur of $total…",
              progressIndeterminate = false,
              progressFraction = cur.toFloat() / total.coerceAtLeast(1)
            )
          }
        )

        val ready = AcquisitionResult.ReadyPdf(
          stagedPdfFile = outPdf,
          method = AcquisitionMethod.METHOD_H_IMAGES_TO_PDF,
          sharedDisplayName = desiredFilename ?: "Images_Document",
          isNewlyGeneratedPdf = true,
        )
        val saved = processAndPublishReadyPdf(
          jobId = jobId,
          operationDir = operationDir,
          readyPdf = ready,
          settings = effectiveSettings,
          overrides = overrides.copy(customFilename = desiredFilename ?: overrides.customFilename),
          isFromShare = false,
        )
        withContext(Dispatchers.Main) { onCompleted(saved) }
      } catch (_: CancellationException) {
        notificationManager.cancelProgress(jobId)
        updateState(jobId, OperationState.CANCELLED, "Cancelled.")
      } catch (e: Exception) {
        notificationManager.cancelProgress(jobId)
        val fail = AcquisitionFailure(
          category = FailureCategory.INVALID_OR_CORRUPT_PDF,
          title = "Image-to-PDF failed",
          explanation = e.message ?: "Unable to combine selected images into a PDF."
        )
        _activeJobState.value = ActiveJobUiState(jobId, OperationState.FAILED, fail.title, failure = fail)
        withContext(Dispatchers.Main) { onFailed(fail) }
      } finally {
        activeJobs.remove(jobId)
        tempFileManager.deleteOperationDir(operationDir)
      }
    }
    activeJobs[jobId] = job
    return jobId
  }

  /**
   * Publishes a staged PDF produced directly by PrintService or QuickPDF's built-in Document Browser.
   */
  suspend fun publishStagedPdfDirect(
    stagedFile: File,
    operationDir: File,
    suggestedName: String?,
    sourceUrl: String?,
    method: AcquisitionMethod,
    isNewlyGeneratedPdf: Boolean,
    overrides: ConversionOverrides = ConversionOverrides(),
  ): Result<SavedDocumentResult> = withContext(Dispatchers.IO) {
    val jobId = UUID.randomUUID().toString()
    runCatching {
      val settings = applyOverrides(settingsRepository.getCurrentSettings(), overrides)
      val ready = AcquisitionResult.ReadyPdf(
        stagedPdfFile = stagedFile,
        method = method,
        sharedDisplayName = suggestedName,
        webpageTitle = suggestedName,
        sourceUrl = sourceUrl,
        isNewlyGeneratedPdf = isNewlyGeneratedPdf,
      )
      processAndPublishReadyPdf(
        jobId = jobId,
        operationDir = operationDir,
        readyPdf = ready,
        settings = settings,
        overrides = overrides,
        isFromShare = false,
      )
    }.also {
      tempFileManager.deleteOperationDir(operationDir)
    }
  }

  private suspend fun processAndPublishReadyPdf(
    jobId: String,
    operationDir: File,
    readyPdf: AcquisitionResult.ReadyPdf,
    settings: QuickPdfSettings,
    overrides: ConversionOverrides,
    isFromShare: Boolean,
  ): SavedDocumentResult {
    coroutineContext.ensureActive()
    updateState(jobId, OperationState.VALIDATING, "Validating PDF structure and protection status…", isFromShare)

    val sourceValidation = PdfValidationEngine.validatePdfFile(
      file = readyPdf.stagedPdfFile,
      expectedSourceSha256 = null,
      checkBlankPages = false,
    )
    if (!sourceValidation.isValid) {
      throw IllegalStateException(sourceValidation.errorMessage ?: "Invalid or corrupted PDF document.")
    }

    val sourceAnalysis = sourceValidation.analysis
    val protectionDecision = if (readyPdf.isNewlyGeneratedPdf) {
      ProtectionDecision(preserveOriginalBytes = true, reason = null)
    } else {
      OfficialDocumentProtection.evaluate(
        analysis = sourceAnalysis,
        settings = settings,
        bypassProtectionConfirmed = overrides.bypassProtectionConfirmed,
      )
    }

    val finalStagedFile: File
    val preservedOriginalBytes: Boolean
    var warningMessage: String? = null

    if (protectionDecision.preserveOriginalBytes) {
      finalStagedFile = readyPdf.stagedPdfFile
      preservedOriginalBytes = !readyPdf.isNewlyGeneratedPdf
    } else {
      updateState(jobId, OperationState.PROCESSING, "Formatting PDF (${settings.paperSize.label})…", isFromShare)
      val transformedFile = tempFileManager.createTempFile(operationDir, "transformed", ".pdf")
      val transformResult = PdfTransformationEngine.transformPdf(
        sourceFile = readyPdf.stagedPdfFile,
        outputFile = transformedFile,
        settings = settings,
        onPageProgress = { cur, total ->
          _activeJobState.value = ActiveJobUiState(
            jobId = jobId,
            state = OperationState.PROCESSING,
            statusMessage = "Formatting page $cur of $total…",
            progressIndeterminate = false,
            progressFraction = cur.toFloat() / total.coerceAtLeast(1),
            isFromShareIntent = isFromShare,
          )
        }
      )
      finalStagedFile = transformResult.outputFile
      preservedOriginalBytes = false
      warningMessage = transformResult.clippingWarning
    }

    // Validate output BEFORE publishing to Downloads
    updateState(jobId, OperationState.VERIFYING, "Verifying PDF integrity…", isFromShare)
    val outputValidation = PdfValidationEngine.validatePdfFile(
      file = finalStagedFile,
      expectedSourceSha256 = if (preservedOriginalBytes) sourceAnalysis.sha256 else null,
      checkBlankPages = !preservedOriginalBytes || readyPdf.isNewlyGeneratedPdf,
    )
    if (!outputValidation.isValid) {
      throw IllegalStateException(outputValidation.errorMessage ?: "Output PDF failed integrity verification.")
    }
    if (outputValidation.warnings.isNotEmpty() && warningMessage == null) {
      warningMessage = outputValidation.warnings.joinToString(" ")
    }

    val outputAnalysis = outputValidation.analysis

    // SHA-256 duplicate detection
    val duplicateCheck = if (settings.sha256DuplicateDetection) {
      duplicateDetector.findIdentical(outputAnalysis.sha256)
    } else {
      DuplicateCheckResult(false)
    }

    if (duplicateCheck.isDuplicate &&
      settings.duplicatePolicy == DuplicatePolicy.SKIP_IDENTICAL &&
      duplicateCheck.existingRecord != null
    ) {
      val existing = duplicateCheck.existingRecord
      notificationManager.cancelProgress(jobId)
      if (settings.successNotificationEnabled) {
        notificationManager.showDuplicateSkipped(existing.displayName, existing.contentUri, settings)
      }
      val skippedResult = SavedDocumentResult(
        historyId = existing.id,
        displayName = existing.displayName,
        contentUri = existing.contentUri,
        destinationLabel = existing.destinationLabel,
        pageCount = existing.pageCount,
        fileSizeBytes = existing.fileSizeBytes,
        sha256 = existing.sha256,
        acquisitionMethod = readyPdf.method,
        preservedOriginalBytes = preservedOriginalBytes,
        protectionNote = protectionDecision.reason,
        isDuplicateDetected = true,
        skippedAsIdentical = true,
        warningMessage = "Identical file already saved as ${existing.displayName}.",
      )
      _activeJobState.value = ActiveJobUiState(
        jobId = jobId,
        state = OperationState.COMPLETED,
        statusMessage = "Already saved as ${existing.displayName}",
        progressIndeterminate = false,
        progressFraction = 1f,
        result = skippedResult,
        isFromShareIntent = isFromShare,
      )
      return skippedResult
    }

    // Generate sanitized automatic filename
    val desiredFilename = FilenameGenerator.generate(
      FilenameGenerator.FilenameInputs(
        userOverrideName = overrides.customFilename,
        serverFilename = readyPdf.suggestedServerName,
        sharedDisplayName = readyPdf.sharedDisplayName,
        pdfTitleMetadata = sourceAnalysis.title,
        webpageTitle = readyPdf.webpageTitle,
        sourceUrl = readyPdf.sourceUrl,
        template = settings.filenameTemplate,
        dateFormat = settings.dateFormat,
      )
    )

    updateState(jobId, OperationState.SAVING, "Saving $desiredFilename…", isFromShare)

    val replaceUri = overrides.replaceExistingUri?.let { Uri.parse(it) }
    val published = storageManager.publishPdf(
      validatedSourceFile = finalStagedFile,
      desiredDisplayName = desiredFilename,
      settings = settings,
      replaceTargetUri = replaceUri,
    ).getOrThrow()

    val pageSummary = buildPageSizeSummary(outputAnalysis, settings)
    val historyId = if (settings.saveHistory) {
      historyRepository.recordDownload(
        DownloadHistoryEntity(
          displayName = published.displayName,
          contentUri = published.contentUri.toString(),
          destinationLabel = published.destinationLabel,
          pageCount = outputAnalysis.pageCount,
          fileSizeBytes = published.fileSizeBytes,
          sha256 = published.sha256,
          acquisitionMethod = readyPdf.method.label,
          preservedOriginalBytes = preservedOriginalBytes,
          protectionNote = protectionDecision.reason,
          paperSizeSummary = pageSummary,
          fileAvailable = true,
        )
      )
    } else 0L

    val savedResult = SavedDocumentResult(
      historyId = historyId,
      displayName = published.displayName,
      contentUri = published.contentUri.toString(),
      destinationLabel = published.destinationLabel,
      pageCount = outputAnalysis.pageCount,
      fileSizeBytes = published.fileSizeBytes,
      sha256 = published.sha256,
      acquisitionMethod = readyPdf.method,
      preservedOriginalBytes = preservedOriginalBytes,
      protectionNote = protectionDecision.reason,
      isDuplicateDetected = duplicateCheck.isDuplicate,
      skippedAsIdentical = false,
      warningMessage = warningMessage,
    )

    notificationManager.cancelProgress(jobId)
    if (settings.successNotificationEnabled) {
      notificationManager.showSuccess(savedResult, settings)
    }

    _activeJobState.value = ActiveJobUiState(
      jobId = jobId,
      state = OperationState.COMPLETED,
      statusMessage = "Saved ${published.displayName}",
      progressIndeterminate = false,
      progressFraction = 1f,
      result = savedResult,
      isFromShareIntent = isFromShare,
    )
    return savedResult
  }

  private fun applyOverrides(base: QuickPdfSettings, overrides: ConversionOverrides): QuickPdfSettings {
    return base.copy(
      paperSize = overrides.paperSize ?: base.paperSize,
      orientation = overrides.orientation ?: base.orientation,
      marginMode = overrides.marginMode ?: base.marginMode,
      scalingMode = overrides.scalingMode ?: base.scalingMode,
      pageRangeSpec = overrides.pageRangeSpec ?: base.pageRangeSpec,
      qualityPreset = overrides.qualityPreset ?: base.qualityPreset,
      colorMode = overrides.colorMode ?: base.colorMode,
      storageDestination = overrides.storageDestination ?: base.storageDestination,
      previewBeforeSaving = overrides.previewBeforeSaving ?: base.previewBeforeSaving,
    )
  }

  private fun buildPageSizeSummary(analysis: com.example.model.PdfAnalysis, settings: QuickPdfSettings): String {
    val first = analysis.pageGeometries.firstOrNull() ?: return "${settings.paperSize.label} • ${settings.orientation.label}"
    val wMm = (first.widthPt * 25.4f / 72f).toInt()
    val hMm = (first.heightPt * 25.4f / 72f).toInt()
    val orient = if (first.widthPt > first.heightPt) "Landscape" else "Portrait"
    val approxName = when {
      kotlin.math.abs(wMm - 210) <= 4 && kotlin.math.abs(hMm - 297) <= 4 -> "A4"
      kotlin.math.abs(wMm - 297) <= 4 && kotlin.math.abs(hMm - 210) <= 4 -> "A4"
      kotlin.math.abs(wMm - 216) <= 4 && kotlin.math.abs(hMm - 279) <= 4 -> "Letter"
      kotlin.math.abs(wMm - 297) <= 4 && kotlin.math.abs(hMm - 420) <= 4 -> "A3"
      else -> "${wMm}×${hMm} mm"
    }
    return "$approxName $orient"
  }

  private fun updateState(
    jobId: String,
    state: OperationState,
    message: String,
    isFromShare: Boolean = false,
  ) {
    _activeJobState.value = ActiveJobUiState(
      jobId = jobId,
      state = state,
      statusMessage = message,
      progressIndeterminate = true,
      isFromShareIntent = isFromShare,
    )
  }
}
