package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.QuickPdfApplication
import com.example.data.DownloadHistoryEntity
import com.example.engine.FilenameGenerator
import com.example.engine.PdfMetadataReader
import com.example.engine.ShareIntentParser
import com.example.model.AcquisitionFailure
import com.example.model.AcquisitionMethod
import com.example.model.ActiveJobUiState
import com.example.model.ConversionOverrides
import com.example.model.OperationMode
import com.example.model.PdfAnalysis
import com.example.model.QuickPdfSettings
import com.example.model.SavedDocumentResult
import com.example.model.SettingsPreset
import com.example.model.StorageDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class MainTab {
  HOME,
  HISTORY,
  SETTINGS,
}

enum class HistorySortOrder(val label: String) {
  NEWEST("Newest first"),
  OLDEST("Oldest first"),
  NAME_ASC("Name (A–Z)"),
  SIZE_DESC("Largest first"),
}

enum class HistoryFilter(val label: String) {
  ALL("All"),
  PROTECTED("Protected"),
  AVAILABLE("Available"),
  MISSING("Missing"),
}

enum class InfoPageType(val title: String) {
  VIRTUAL_PRINTER_SETUP("Virtual PDF Printer"),
  TECHNICAL_LIMITATIONS("Technical Limitations"),
  PERMISSIONS("Permissions & Privacy"),
  LICENSES("Open-Source Licenses"),
  HELP("QuickPDF Help"),
}

sealed class SecondaryScreen {
  data class DocumentBrowser(val initialUrl: String? = null) : SecondaryScreen()
  data object ImagesToPdf : SecondaryScreen()
  data class PdfPreview(val uriString: String, val title: String) : SecondaryScreen()
  data class InfoPage(val type: InfoPageType) : SecondaryScreen()
}

sealed class UiEvent {
  data class ShowSnackbar(val message: String) : UiEvent()
  data object FinishToSourceApp : UiEvent()
  data class OpenPdfExternal(val uriString: String) : UiEvent()
  data class SharePdfExternal(val uriString: String) : UiEvent()
  data class ShareExportedSettingsFile(val file: File) : UiEvent()
}

data class PendingSharePrompt(
  val intent: Intent,
  val suggestedFilename: String,
  val isAlwaysAskMode: Boolean,
)

class QuickPdfViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as QuickPdfApplication).container
  private val settingsRepo = container.settingsRepository
  private val historyRepo = container.historyRepository
  private val jobManager = container.conversionJobManager
  private val storageManager = container.storageManager
  private val tempFileManager = container.tempFileManager

  val settings: StateFlow<QuickPdfSettings> = settingsRepo.settingsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = QuickPdfSettings()
  )

  val activeJobState: StateFlow<ActiveJobUiState?> = jobManager.activeJobState

  private val _selectedTab = MutableStateFlow(MainTab.HOME)
  val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

  private val _secondaryScreen = MutableStateFlow<SecondaryScreen?>(null)
  val secondaryScreen: StateFlow<SecondaryScreen?> = _secondaryScreen.asStateFlow()

  // True when launched from Sharesheet in Instant Save / Original Document mode (suppresses dashboard!)
  private val _isShareHeadlessSession = MutableStateFlow(false)
  val isShareHeadlessSession: StateFlow<Boolean> = _isShareHeadlessSession.asStateFlow()

  private val _pendingSharePrompt = MutableStateFlow<PendingSharePrompt?>(null)
  val pendingSharePrompt: StateFlow<PendingSharePrompt?> = _pendingSharePrompt.asStateFlow()

  private val _showQuickSettingsEditor = MutableStateFlow(false)
  val showQuickSettingsEditor: StateFlow<Boolean> = _showQuickSettingsEditor.asStateFlow()

  private val _showPasteLinkDialog = MutableStateFlow(false)
  val showPasteLinkDialog: StateFlow<Boolean> = _showPasteLinkDialog.asStateFlow()

  private val _renameDialogTarget = MutableStateFlow<DownloadHistoryEntity?>(null)
  val renameDialogTarget: StateFlow<DownloadHistoryEntity?> = _renameDialogTarget.asStateFlow()

  private val _detailDialogTarget = MutableStateFlow<DownloadHistoryEntity?>(null)
  val detailDialogTarget: StateFlow<DownloadHistoryEntity?> = _detailDialogTarget.asStateFlow()

  private val _historySearchQuery = MutableStateFlow("")
  val historySearchQuery: StateFlow<String> = _historySearchQuery.asStateFlow()

  private val _historySortOrder = MutableStateFlow(HistorySortOrder.NEWEST)
  val historySortOrder: StateFlow<HistorySortOrder> = _historySortOrder.asStateFlow()

  private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
  val historyFilter: StateFlow<HistoryFilter> = _historyFilter.asStateFlow()

  private val _selectedImages = MutableStateFlow<List<Uri>>(emptyList())
  val selectedImages: StateFlow<List<Uri>> = _selectedImages.asStateFlow()

  private val _tempCacheSizeBytes = MutableStateFlow(0L)
  val tempCacheSizeBytes: StateFlow<Long> = _tempCacheSizeBytes.asStateFlow()

  private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
  val events = _events.asSharedFlow()

  private var lastShareIntentForRetry: Intent? = null

  val recentDownloads: StateFlow<List<DownloadHistoryEntity>> = historyRepo.recentHistory.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = emptyList()
  )

  val allHistoryCountAndBytes: StateFlow<Pair<Int, Long>> = historyRepo.allHistory
    .combine(_historyFilter) { list, _ ->
      val available = list.filter { it.fileAvailable }
      available.size to available.sumOf { it.fileSizeBytes }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0 to 0L)

  val filteredHistory: StateFlow<List<DownloadHistoryEntity>> = combine(
    historyRepo.allHistory,
    _historySearchQuery,
    _historySortOrder,
    _historyFilter,
  ) { items, query, sort, filter ->
    val q = query.trim().lowercase()
    val filtered = items.filter { item ->
      val matchesQuery = q.isEmpty() ||
        item.displayName.lowercase().contains(q) ||
        item.destinationLabel.lowercase().contains(q) ||
        item.acquisitionMethod.lowercase().contains(q)
      val matchesFilter = when (filter) {
        HistoryFilter.ALL -> true
        HistoryFilter.PROTECTED -> item.preservedOriginalBytes
        HistoryFilter.AVAILABLE -> item.fileAvailable
        HistoryFilter.MISSING -> !item.fileAvailable
      }
      matchesQuery && matchesFilter
    }
    when (sort) {
      HistorySortOrder.NEWEST -> filtered.sortedByDescending { it.createdAtMillis }
      HistorySortOrder.OLDEST -> filtered.sortedBy { it.createdAtMillis }
      HistorySortOrder.NAME_ASC -> filtered.sortedBy { it.displayName.lowercase() }
      HistorySortOrder.SIZE_DESC -> filtered.sortedByDescending { it.fileSizeBytes }
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  init {
    refreshStorageAndHistory()
  }

  fun refreshStorageAndHistory() {
    viewModelScope.launch(Dispatchers.IO) {
      historyRepo.refreshAvailability()
      _tempCacheSizeBytes.value = tempFileManager.totalTempSizeBytes()
    }
  }

  fun selectTab(tab: MainTab) {
    _selectedTab.value = tab
    if (tab == MainTab.HISTORY) {
      refreshStorageAndHistory()
    }
  }

  fun openSecondaryScreen(screen: SecondaryScreen) {
    _isShareHeadlessSession.value = false
    _secondaryScreen.value = screen
  }

  fun closeSecondaryScreen() {
    _secondaryScreen.value = null
  }

  fun setShowQuickSettingsEditor(show: Boolean) {
    _showQuickSettingsEditor.value = show
  }

  fun setShowPasteLinkDialog(show: Boolean) {
    _showPasteLinkDialog.value = show
  }

  fun setHistorySearchQuery(query: String) {
    _historySearchQuery.value = query
  }

  fun setHistorySortOrder(order: HistorySortOrder) {
    _historySortOrder.value = order
  }

  fun setHistoryFilter(filter: HistoryFilter) {
    _historyFilter.value = filter
  }

  /**
   * Routes incoming Android intents (Sharesheet SEND/SEND_MULTIPLE/VIEW, Notification Rename, App Shortcuts).
   */
  fun handleIncomingIntent(intent: Intent?) {
    if (intent == null) return
    when (intent.action) {
      "com.quickpdf.android.ACTION_OPEN_BROWSER" -> {
        openSecondaryScreen(SecondaryScreen.DocumentBrowser(null))
        return
      }
      "com.quickpdf.android.ACTION_IMAGES_TO_PDF" -> {
        openSecondaryScreen(SecondaryScreen.ImagesToPdf)
        return
      }
      com.example.notification.QuickPdfNotificationManager.ACTION_OPEN_RENAME -> {
        val histId = intent.getLongExtra(
          com.example.notification.QuickPdfNotificationManager.EXTRA_RENAME_HISTORY_ID,
          -1L
        )
        if (histId > 0L) {
          viewModelScope.launch {
            historyRepo.getById(histId)?.let { entity ->
              _selectedTab.value = MainTab.HISTORY
              _renameDialogTarget.value = entity
            }
          }
        }
        return
      }
    }

    if (!ShareIntentParser.isSupportedShareOrViewIntent(intent)) return

    lastShareIntentForRetry = Intent(intent)
    viewModelScope.launch {
      val currentSettings = settingsRepo.getCurrentSettings()
      when (currentSettings.operationMode) {
        OperationMode.INSTANT_SAVE,
        OperationMode.ORIGINAL_DOCUMENT -> {
          _isShareHeadlessSession.value = true
          executeShareJob(
            intent = intent,
            overrides = ConversionOverrides(),
            allowPlainText = false,
            returnAfterSave = currentSettings.returnToSourceApp,
          )
        }
        OperationMode.QUICK_SETTINGS -> {
          _isShareHeadlessSession.value = true
          _pendingSharePrompt.value = PendingSharePrompt(
            intent = Intent(intent),
            suggestedFilename = deriveQuickSuggestedName(intent),
            isAlwaysAskMode = false,
          )
        }
        OperationMode.ALWAYS_ASK -> {
          _isShareHeadlessSession.value = true
          _pendingSharePrompt.value = PendingSharePrompt(
            intent = Intent(intent),
            suggestedFilename = deriveQuickSuggestedName(intent),
            isAlwaysAskMode = true,
          )
        }
      }
    }
  }

  fun confirmSharePrompt(overrides: ConversionOverrides) {
    val prompt = _pendingSharePrompt.value ?: return
    _pendingSharePrompt.value = null
    viewModelScope.launch {
      val current = settingsRepo.getCurrentSettings()
      executeShareJob(
        intent = prompt.intent,
        overrides = overrides,
        allowPlainText = false,
        returnAfterSave = current.returnToSourceApp && overrides.previewBeforeSaving != true,
      )
    }
  }

  fun cancelSharePrompt() {
    _pendingSharePrompt.value = null
    if (_isShareHeadlessSession.value) {
      _events.tryEmit(UiEvent.FinishToSourceApp)
    }
  }

  fun retryLastShareJob(allowPlainText: Boolean = false) {
    val intent = lastShareIntentForRetry ?: return
    viewModelScope.launch {
      val current = settingsRepo.getCurrentSettings()
      executeShareJob(
        intent = intent,
        overrides = ConversionOverrides(),
        allowPlainText = allowPlainText,
        returnAfterSave = current.returnToSourceApp,
      )
    }
  }

  private fun executeShareJob(
    intent: Intent,
    overrides: ConversionOverrides,
    allowPlainText: Boolean,
    returnAfterSave: Boolean,
  ) {
    jobManager.startShareIntentJob(
      intent = intent,
      overrides = overrides,
      allowPlainTextConversion = allowPlainText,
      onCompleted = { result ->
        if (overrides.previewBeforeSaving == true) {
          _isShareHeadlessSession.value = false
          jobManager.clearActiveJobState()
          openSecondaryScreen(SecondaryScreen.PdfPreview(result.contentUri, result.displayName))
        } else if (_isShareHeadlessSession.value && returnAfterSave) {
          jobManager.clearActiveJobState()
          _events.tryEmit(UiEvent.FinishToSourceApp)
        } else {
          _isShareHeadlessSession.value = false
          _events.tryEmit(UiEvent.ShowSnackbar("Saved ${result.displayName} to ${result.destinationLabel}"))
        }
      },
      onFailed = { _ ->
        // Keep activeJobState showing the honest AcquisitionFailure card with real fallbacks
      }
    )
  }

  fun downloadFromPastedUrl(url: String) {
    _showPasteLinkDialog.value = false
    jobManager.startDirectUrlJob(
      url = url,
      allowImageResponse = false,
      onCompleted = { result ->
        _events.tryEmit(UiEvent.ShowSnackbar("Saved ${result.displayName} to ${result.destinationLabel}"))
      },
      onFailed = { _ -> }
    )
  }

  fun convertExistingFileUri(uri: Uri) {
    jobManager.startExistingFileConversionJob(
      uri = uri,
      onCompleted = { result ->
        _events.tryEmit(UiEvent.ShowSnackbar("Saved ${result.displayName} (${result.pageCount} pages)"))
      },
      onFailed = { _ -> }
    )
  }

  fun addImages(uris: List<Uri>) {
    _selectedImages.value = (_selectedImages.value + uris).distinct()
  }

  fun removeImageAt(index: Int) {
    val list = _selectedImages.value.toMutableList()
    if (index in list.indices) {
      list.removeAt(index)
      _selectedImages.value = list
    }
  }

  fun moveImage(fromIndex: Int, toIndex: Int) {
    val list = _selectedImages.value.toMutableList()
    if (fromIndex in list.indices && toIndex in list.indices) {
      val item = list.removeAt(fromIndex)
      list.add(toIndex, item)
      _selectedImages.value = list
    }
  }

  fun clearSelectedImages() {
    _selectedImages.value = emptyList()
  }

  fun convertSelectedImagesToPdf(customName: String?) {
    val images = _selectedImages.value
    if (images.isEmpty()) return
    jobManager.startImagesToPdfJob(
      imageUris = images,
      desiredFilename = customName?.trim()?.takeIf { it.isNotBlank() },
      onCompleted = { result ->
        _selectedImages.value = emptyList()
        closeSecondaryScreen()
        _events.tryEmit(UiEvent.ShowSnackbar("Saved ${result.displayName} (${result.pageCount} pages)"))
      },
      onFailed = { fail ->
        _events.tryEmit(UiEvent.ShowSnackbar(fail.title))
      }
    )
  }

  /**
   * Publishes a PDF captured inside QuickPDF's own Document Browser (blob download, direct download, or WebView capture).
   */
  fun saveBrowserStagedPdf(
    stagedFile: File,
    operationDir: File,
    suggestedName: String?,
    sourceUrl: String?,
    isNewlyGenerated: Boolean,
  ) {
    viewModelScope.launch {
      val result = jobManager.publishStagedPdfDirect(
        stagedFile = stagedFile,
        operationDir = operationDir,
        suggestedName = suggestedName,
        sourceUrl = sourceUrl,
        method = AcquisitionMethod.METHOD_E_DOCUMENT_BROWSER,
        isNewlyGeneratedPdf = isNewlyGenerated,
      )
      result.onSuccess { saved ->
        _events.tryEmit(UiEvent.ShowSnackbar("Saved ${saved.displayName} to ${saved.destinationLabel}"))
      }.onFailure { err ->
        _events.tryEmit(UiEvent.ShowSnackbar(err.message ?: "Could not save document from browser"))
      }
    }
  }

  fun downloadBrowserUrlWithSession(url: String, cookieHeader: String?, userAgent: String?) {
    jobManager.startDirectUrlJob(
      url = url,
      cookieHeader = cookieHeader,
      userAgent = userAgent,
      methodOverride = AcquisitionMethod.METHOD_E_DOCUMENT_BROWSER,
      onCompleted = { saved ->
        _events.tryEmit(UiEvent.ShowSnackbar("Saved ${saved.displayName} to ${saved.destinationLabel}"))
      },
      onFailed = { fail ->
        _events.tryEmit(UiEvent.ShowSnackbar(fail.title))
      }
    )
  }

  fun cancelActiveJob() {
    val jobId = activeJobState.value?.jobId ?: return
    jobManager.cancelJob(jobId)
    if (_isShareHeadlessSession.value) {
      jobManager.clearActiveJobState()
      _events.tryEmit(UiEvent.FinishToSourceApp)
    }
  }

  fun dismissActiveJobOverlay(returnIfShare: Boolean = false) {
    val wasShare = _isShareHeadlessSession.value
    jobManager.clearActiveJobState()
    if (wasShare && returnIfShare) {
      _events.tryEmit(UiEvent.FinishToSourceApp)
    } else {
      _isShareHeadlessSession.value = false
    }
  }

  fun updateSettings(transform: (QuickPdfSettings) -> QuickPdfSettings) {
    viewModelScope.launch {
      settingsRepo.updateSettings(transform)
    }
  }

  fun applyPreset(preset: SettingsPreset) {
    viewModelScope.launch {
      settingsRepo.applyPreset(preset)
      _events.tryEmit(UiEvent.ShowSnackbar("Preset applied: ${preset.label}"))
    }
  }

  fun setCustomDirectory(treeUri: Uri, label: String) {
    viewModelScope.launch {
      settingsRepo.updateSettings {
        it.copy(
          storageDestination = StorageDestination.CUSTOM_DIRECTORY,
          customDirectoryUri = treeUri.toString(),
          customDirectoryLabel = label,
        )
      }
      _events.tryEmit(UiEvent.ShowSnackbar("Destination updated: $label"))
    }
  }

  fun requestRename(entity: DownloadHistoryEntity) {
    _renameDialogTarget.value = entity
  }

  fun dismissRename() {
    _renameDialogTarget.value = null
  }

  fun performRename(entity: DownloadHistoryEntity, newName: String) {
    _renameDialogTarget.value = null
    viewModelScope.launch(Dispatchers.IO) {
      storageManager.renameSavedPdf(entity.contentUri, newName)
        .onSuccess { (finalName, finalUri) ->
          historyRepo.updateNameAndUri(entity.id, finalName, finalUri)
          _events.tryEmit(UiEvent.ShowSnackbar("Renamed to $finalName"))
        }
        .onFailure { err ->
          _events.tryEmit(UiEvent.ShowSnackbar(err.message ?: "Rename failed"))
        }
    }
  }

  fun showDetails(entity: DownloadHistoryEntity) {
    _detailDialogTarget.value = entity
  }

  fun dismissDetails() {
    _detailDialogTarget.value = null
  }

  fun removeFromHistoryOnly(entity: DownloadHistoryEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      historyRepo.removeFromHistory(entity.id)
      _events.tryEmit(UiEvent.ShowSnackbar("Removed from history (file kept on device)"))
    }
  }

  fun deleteFileAndHistory(entity: DownloadHistoryEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      storageManager.deleteSavedPdf(entity.contentUri)
        .onSuccess {
          historyRepo.removeFromHistory(entity.id)
          _events.tryEmit(UiEvent.ShowSnackbar("Deleted ${entity.displayName}"))
        }
        .onFailure { err ->
          _events.tryEmit(UiEvent.ShowSnackbar(err.message ?: "Could not delete file"))
        }
    }
  }

  fun clearAllHistory() {
    viewModelScope.launch(Dispatchers.IO) {
      historyRepo.clearAllHistory()
      _events.tryEmit(UiEvent.ShowSnackbar("Download history cleared (saved PDFs untouched)"))
    }
  }

  fun clearTemporaryFiles() {
    viewModelScope.launch(Dispatchers.IO) {
      val freed = tempFileManager.sweepAbandonedFiles(forceAll = true)
      _tempCacheSizeBytes.value = tempFileManager.totalTempSizeBytes()
      _events.tryEmit(
        UiEvent.ShowSnackbar("Cleared temporary files (${com.example.notification.QuickPdfNotificationManager.formatBytes(freed)})")
      )
    }
  }

  fun clearBrowserData() {
    viewModelScope.launch(Dispatchers.Main) {
      runCatching {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
      }
      _events.tryEmit(UiEvent.ShowSnackbar("Cleared Document Browser cookies and website data"))
    }
  }

  fun exportSettingsJson() {
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        val json = settingsRepo.exportNonSensitiveSettingsJson()
        val exportFile = tempFileManager.createExportFile("QuickPDF_Settings.json")
        exportFile.writeText(json, Charsets.UTF_8)
        _events.tryEmit(UiEvent.ShareExportedSettingsFile(exportFile))
      }.onFailure {
        _events.tryEmit(UiEvent.ShowSnackbar("Could not export settings"))
      }
    }
  }

  fun importSettingsJsonFromUri(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val text = runCatching {
        getApplication<Application>().contentResolver.openInputStream(uri)?.use {
          it.bufferedReader(Charsets.UTF_8).readText()
        }
      }.getOrNull()
      if (text.isNullOrBlank()) {
        _events.tryEmit(UiEvent.ShowSnackbar("Could not read selected settings file"))
        return@launch
      }
      settingsRepo.importNonSensitiveSettingsJson(text)
        .onSuccess { _events.tryEmit(UiEvent.ShowSnackbar("Settings imported successfully")) }
        .onFailure { err -> _events.tryEmit(UiEvent.ShowSnackbar(err.message ?: "Invalid settings file")) }
    }
  }

  suspend fun inspectPdfUri(uriString: String): PdfAnalysis? = withContext(Dispatchers.IO) {
    val opDir = tempFileManager.createOperationDir("inspect_${System.nanoTime()}")
    try {
      val tempPdf = tempFileManager.createTempFile(opDir, "inspect", ".pdf")
      val input = getApplication<Application>().contentResolver.openInputStream(Uri.parse(uriString))
        ?: return@withContext null
      input.use { stream ->
        FileOutputStream(tempPdf).use { out ->
          stream.copyTo(out)
        }
      }
      PdfMetadataReader.analyze(tempPdf, checkBlankPages = false)
    } catch (_: Exception) {
      null
    } finally {
      tempFileManager.deleteOperationDir(opDir)
    }
  }

  fun openExternalPdf(uriString: String) {
    _events.tryEmit(UiEvent.OpenPdfExternal(uriString))
  }

  fun shareExternalPdf(uriString: String) {
    _events.tryEmit(UiEvent.SharePdfExternal(uriString))
  }

  fun createBrowserStagingPair(prefix: String, suffix: String): Pair<File, File> {
    val opDir = tempFileManager.createOperationDir("browser_${System.nanoTime()}")
    val file = tempFileManager.createTempFile(opDir, prefix, suffix)
    return opDir to file
  }

  private fun deriveQuickSuggestedName(intent: Intent): String {
    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
    return FilenameGenerator.generate(
      FilenameGenerator.FilenameInputs(
        webpageTitle = subject,
        template = settings.value.filenameTemplate,
        dateFormat = settings.value.dateFormat,
      )
    ).removeSuffix(".pdf")
  }
}
