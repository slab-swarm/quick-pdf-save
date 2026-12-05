package com.example.engine

import com.example.model.AcquisitionFailure
import com.example.model.AcquisitionMethod
import com.example.model.FailureCategory
import com.example.model.QuickPdfSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class AcquisitionResult {
  data class ReadyPdf(
    val stagedPdfFile: File,
    val method: AcquisitionMethod,
    val suggestedServerName: String? = null,
    val sharedDisplayName: String? = null,
    val webpageTitle: String? = null,
    val sourceUrl: String? = null,
    val isNewlyGeneratedPdf: Boolean = false,
  ) : AcquisitionResult()

  data class Failed(val failure: AcquisitionFailure) : AcquisitionResult()
}

/**
 * Deterministic hybrid acquisition engine following QuickPDF's strict priority order:
 * 1. Actual readable PDF stream (Method A)
 * 2. Decoded data: URL bytes / Image streams / Shared HTML attachment (Method D / H)
 * 3. Accessible HTTPS PDF URL (Method B)
 * 4. Shared HTML text (Method D)
 * 5. Accessible public HTML webpage URL (Method C — refuses login/CAPTCHA/error pages!)
 * 6. Chrome blob: or session-dependent URL -> Honest explanation + Virtual Printer / Document Browser fallbacks
 */
class DocumentAcquisitionEngine(
  private val secureDownloadHandler: SecureDownloadHandler,
  private val tempFileManager: TemporaryFileManager,
) {

  suspend fun acquireFromPayload(
    payload: ParsedSharePayload,
    settings: QuickPdfSettings,
    allowPlainTextConversion: Boolean = false,
    onStatus: (String) -> Unit = {},
  ): AcquisitionResult = withContext(Dispatchers.IO) {
    if (payload.isEmpty) {
      return@withContext AcquisitionResult.Failed(
        AcquisitionFailure(
          category = FailureCategory.UNSUPPORTED_INPUT,
          title = "No document content received",
          explanation = payload.streamReadError
            ?: "The sharing app did not include a readable document, link, or image."
        )
      )
    }

    // Priority 1: Prefer actual PDF bytes in shared streams (Method A)
    val pdfStreams = payload.stagedStreams.filter { it.detectedType == DetectedContentType.PDF }
    if (pdfStreams.isNotEmpty()) {
      onStatus("Processing available PDF content…")
      val primary = pdfStreams.first()
      return@withContext AcquisitionResult.ReadyPdf(
        stagedPdfFile = primary.stagedFile,
        method = AcquisitionMethod.METHOD_A_DIRECT_PDF,
        sharedDisplayName = primary.displayName ?: payload.subject,
        isNewlyGeneratedPdf = false,
      )
    }

    // Priority 2: Decoded data: URL bytes (Method D)
    val dataInput = payload.dataUrlBytesFile
    // Browser shares may attach a favicon or preview alongside the actual PDF link.
    val pdfUrl = DocumentTypeDetector.sharedPdfUrl(payload.urls)
    if (pdfUrl != null && dataInput?.detectedType != DetectedContentType.PDF) {
      return@withContext acquireFromUrl(pdfUrl, payload.operationDir, settings, payload.subject, onStatus = onStatus)
    }
    if (dataInput != null) {
      return@withContext handleStagedFile(
        staged = dataInput,
        subject = payload.subject,
        operationDir = payload.operationDir,
        settings = settings,
        method = AcquisitionMethod.METHOD_D_SHARED_CONTENT,
        onStatus = onStatus
      )
    }

    // Priority 3: Shared images (Method H / D)
    val imageStreams = payload.stagedStreams.filter { DocumentTypeDetector.isImageType(it.detectedType) }
    if (imageStreams.isNotEmpty()) {
      onStatus("Converting ${imageStreams.size} image(s) to PDF…")
      val outPdf = tempFileManager.createTempFile(payload.operationDir, "images_out", ".pdf")
      return@withContext runCatching {
        ImageToPdfEngine.convertImageFilesToPdf(
          imageFiles = imageStreams.map { it.stagedFile },
          outputFile = outPdf,
          settings = settings,
        )
        AcquisitionResult.ReadyPdf(
          stagedPdfFile = outPdf,
          method = AcquisitionMethod.METHOD_H_IMAGES_TO_PDF,
          sharedDisplayName = imageStreams.first().displayName ?: payload.subject ?: "Images_Document",
          isNewlyGeneratedPdf = true,
        )
      }.getOrElse { err ->
        AcquisitionResult.Failed(
          AcquisitionFailure(
            category = FailureCategory.INVALID_OR_CORRUPT_PDF,
            title = "Image conversion failed",
            explanation = err.message ?: "Could not decode the shared image(s) safely."
          )
        )
      }
    }

    // Priority 4: Shared HTML attachment or text file stream (Method D)
    val htmlStream = payload.stagedStreams.firstOrNull {
      it.detectedType == DetectedContentType.HTML_DOCUMENT ||
        it.detectedType == DetectedContentType.PLAIN_TEXT
    }
    if (htmlStream != null) {
      return@withContext handleStagedFile(
        staged = htmlStream,
        subject = payload.subject,
        operationDir = payload.operationDir,
        settings = settings,
        method = AcquisitionMethod.METHOD_D_SHARED_CONTENT,
        onStatus = onStatus
      )
    }

    // Detect if a shared stream was actually corrupted/HTML-error masquerading as PDF
    val otherStream = payload.stagedStreams.firstOrNull()
    if (otherStream != null) {
      return@withContext handleNonPdfStreamFailure(otherStream)
    }

    // Priority 5: External Chrome blob: URL -> Cannot be accessed directly by Android security model
    if (payload.hasExternalBlobUrl && payload.urls.isEmpty()) {
      return@withContext AcquisitionResult.Failed(
        AcquisitionFailure(
          category = FailureCategory.CHROME_BLOB_OR_SESSION,
          title = "Document unavailable directly",
          explanation = "Chrome shared a temporary browser blob link rather than the actual file. QuickPDF cannot access Chrome's private session directly.",
          canOfferVirtualPrinter = true,
          canOfferDocumentBrowser = true,
        )
      )
    }

    // Priority 6: Accessible HTTPS URL (Method B for PDF URL, Method C for accessible HTML webpage)
    val primaryUrl = payload.urls.firstOrNull()
    if (!primaryUrl.isNullOrBlank()) {
      return@withContext acquireFromUrl(
        url = primaryUrl,
        operationDir = payload.operationDir,
        settings = settings,
        subject = payload.subject,
        onStatus = onStatus,
      )
    }

    // Priority 7: Shared EXTRA_HTML_TEXT (Method D)
    if (!payload.htmlText.isNullOrBlank()) {
      onStatus("Converting shared HTML to PDF…")
      val htmlType = DocumentTypeDetector.classifyHtmlSample(payload.htmlText.lowercase())
      if (htmlType != DetectedContentType.HTML_DOCUMENT) {
        return@withContext AcquisitionResult.Failed(
          AcquisitionFailure(
            category = FailureCategory.AUTH_OR_LOGIN_REQUIRED,
            title = "Shared HTML is a login or error page",
            explanation = "QuickPDF detected that the shared HTML appears to be a login, CAPTCHA, or error screen and refused to save it as a document.",
            canOfferVirtualPrinter = true,
            canOfferDocumentBrowser = true,
          )
        )
      }
      val outPdf = tempFileManager.createTempFile(payload.operationDir, "shared_html", ".pdf")
      return@withContext runCatching {
        HtmlConversionEngine.convertHtmlToPdf(
          rawHtml = payload.htmlText,
          documentTitle = payload.subject,
          sourceLabel = "Shared HTML content",
          outputFile = outPdf,
          settings = settings,
        )
        AcquisitionResult.ReadyPdf(
          stagedPdfFile = outPdf,
          method = AcquisitionMethod.METHOD_D_SHARED_CONTENT,
          webpageTitle = payload.subject ?: DocumentTypeDetector.extractHtmlTitle(payload.htmlText),
          isNewlyGeneratedPdf = true,
        )
      }.getOrElse { err ->
        AcquisitionResult.Failed(
          AcquisitionFailure(
            category = FailureCategory.UNSUPPORTED_INPUT,
            title = "HTML conversion failed",
            explanation = err.message ?: "Could not convert the shared HTML into a valid PDF."
          )
        )
      }
    }

    // Priority 8: Explicit plain text conversion vs ambiguous text
    val text = payload.plainText
    if (!text.isNullOrBlank()) {
      if (allowPlainTextConversion) {
        onStatus("Converting text to PDF…")
        val outPdf = tempFileManager.createTempFile(payload.operationDir, "shared_text", ".pdf")
        return@withContext runCatching {
          HtmlConversionEngine.convertFormattedTextToPdf(
            title = payload.subject ?: "Text Document",
            subtitle = null,
            bodyText = text,
            outputFile = outPdf,
            settings = settings,
          )
          AcquisitionResult.ReadyPdf(
            stagedPdfFile = outPdf,
            method = AcquisitionMethod.METHOD_D_SHARED_CONTENT,
            webpageTitle = payload.subject ?: "Text_Document",
            isNewlyGeneratedPdf = true,
          )
        }.getOrElse { err ->
          AcquisitionResult.Failed(
            AcquisitionFailure(
              category = FailureCategory.UNSUPPORTED_INPUT,
              title = "Text conversion failed",
              explanation = err.message ?: "Unable to convert the shared text into a PDF."
            )
          )
        }
      } else {
        // Never silently turn ambiguous shared text into a fake PDF! Ask user explicitly.
        return@withContext AcquisitionResult.Failed(
          AcquisitionFailure(
            category = FailureCategory.UNSUPPORTED_INPUT,
            title = "Plain text received instead of a PDF",
            explanation = "The sharing app sent plain text rather than a PDF file or document link. Choose 'Convert Text to PDF' only if you intend to save this text itself as a PDF.",
            canOfferTextToPdf = true,
            canOfferVirtualPrinter = true,
            rawTextCandidate = text.take(200_000),
          )
        )
      }
    }

    AcquisitionResult.Failed(
      AcquisitionFailure(
        category = FailureCategory.UNSUPPORTED_INPUT,
        title = "Unsupported shared content",
        explanation = payload.streamReadError
          ?: "QuickPDF could not identify a valid PDF, webpage link, or image in the shared data."
      )
    )
  }

  suspend fun acquireFromUrl(
    url: String,
    operationDir: File,
    settings: QuickPdfSettings,
    subject: String? = null,
    cookieHeader: String? = null,
    userAgent: String? = null,
    allowImageResponse: Boolean = true,
    onStatus: (String) -> Unit = {},
  ): AcquisitionResult = withContext(Dispatchers.IO) {
    onStatus("Retrieving document over HTTPS…")
    val downloadFile = tempFileManager.createTempFile(operationDir, "url_download", ".bin")
    when (val dl = secureDownloadHandler.downloadToFile(url, downloadFile, cookieHeader, userAgent)) {
      is DownloadOutcome.Failure -> AcquisitionResult.Failed(dl.failure)
      is DownloadOutcome.Success -> {
        val detected = DocumentTypeDetector.detectDownload(dl.stagedFile, url, dl.finalUrl, dl.contentType, dl.serverFilename, allowImageResponse)
        when (detected) {
          DetectedContentType.PDF -> {
            AcquisitionResult.ReadyPdf(
              stagedPdfFile = dl.stagedFile,
              method = AcquisitionMethod.METHOD_B_DIRECT_URL,
              suggestedServerName = dl.serverFilename,
              webpageTitle = subject,
              sourceUrl = dl.finalUrl,
              isNewlyGeneratedPdf = false,
            )
          }
          DetectedContentType.IMAGE_JPEG,
          DetectedContentType.IMAGE_PNG,
          DetectedContentType.IMAGE_WEBP -> {
            onStatus("Converting downloaded image to PDF…")
            val outPdf = tempFileManager.createTempFile(operationDir, "url_img", ".pdf")
            runCatching {
              ImageToPdfEngine.convertImageFilesToPdf(listOf(dl.stagedFile), outPdf, settings)
              AcquisitionResult.ReadyPdf(
                stagedPdfFile = outPdf,
                method = AcquisitionMethod.METHOD_B_DIRECT_URL,
                suggestedServerName = dl.serverFilename,
                sourceUrl = dl.finalUrl,
                isNewlyGeneratedPdf = true,
              )
            }.getOrElse { err ->
              AcquisitionResult.Failed(
                AcquisitionFailure(
                  category = FailureCategory.INVALID_OR_CORRUPT_PDF,
                  title = "Image conversion failed",
                  explanation = err.message ?: "Downloaded image could not be converted to PDF."
                )
              )
            }
          }
          DetectedContentType.HTML_LOGIN_OR_AUTH_PAGE -> {
            AcquisitionResult.Failed(
              AcquisitionFailure(
                category = FailureCategory.AUTH_OR_LOGIN_REQUIRED,
                title = "Website returned a login page",
                explanation = "Chrome shared a link that requires your active login session. QuickPDF refused to save the login page as your document.",
                sourceUrlForBrowser = url,
                canOfferVirtualPrinter = true,
                canOfferDocumentBrowser = true,
              )
            )
          }
          DetectedContentType.HTML_CAPTCHA_PAGE -> {
            AcquisitionResult.Failed(
              AcquisitionFailure(
                category = FailureCategory.CAPTCHA_DETECTED,
                title = "CAPTCHA verification required",
                explanation = "Open the link in QuickPDF Browser, complete the website’s security check, then download the original PDF.",
                sourceUrlForBrowser = url,
                canOfferVirtualPrinter = true,
                canOfferDocumentBrowser = true,
              )
            )
          }
          DetectedContentType.HTML_ERROR_PAGE -> {
            AcquisitionResult.Failed(
              AcquisitionFailure(
                category = FailureCategory.NETWORK_ERROR,
                title = "Website returned an error page",
                explanation = "The server responded with an HTML error or expired-session page instead of a PDF.",
                sourceUrlForBrowser = url,
                canOfferVirtualPrinter = true,
                canOfferDocumentBrowser = true,
              )
            )
          }
          DetectedContentType.EXPECTED_PDF_MISSING -> AcquisitionResult.Failed(
            AcquisitionFailure(
              category = FailureCategory.INVALID_OR_CORRUPT_PDF,
              title = "Website did not send the original PDF",
              explanation = "Open the link in QuickPDF Browser, complete any website checks, then download the document.",
              sourceUrlForBrowser = url,
              canOfferDocumentBrowser = true,
            )
          )
          DetectedContentType.HTML_DOCUMENT -> {
            onStatus("Converting accessible webpage to PDF…")
            val htmlString = dl.stagedFile.readText(Charsets.UTF_8)
            val title = DocumentTypeDetector.extractHtmlTitle(htmlString) ?: subject
            val outPdf = tempFileManager.createTempFile(operationDir, "webpage", ".pdf")
            runCatching {
              HtmlConversionEngine.convertHtmlToPdf(
                rawHtml = htmlString,
                documentTitle = title,
                sourceLabel = runCatching { java.net.URI(dl.finalUrl).host }.getOrNull(),
                outputFile = outPdf,
                settings = settings,
              )
              AcquisitionResult.ReadyPdf(
                stagedPdfFile = outPdf,
                method = AcquisitionMethod.METHOD_C_HTML_WEBPAGE,
                suggestedServerName = dl.serverFilename,
                webpageTitle = title,
                sourceUrl = dl.finalUrl,
                isNewlyGeneratedPdf = true,
              )
            }.getOrElse {
              AcquisitionResult.Failed(
                AcquisitionFailure(
                  category = FailureCategory.CHROME_BLOB_OR_SESSION,
                  title = "Webpage requires interactive rendering",
                  explanation = "This webpage appears to rely on JavaScript or a live browser session to render the document. Open it in QuickPDF Browser or use the Virtual PDF Printer from Chrome.",
                  sourceUrlForBrowser = url,
                  canOfferVirtualPrinter = true,
                  canOfferDocumentBrowser = true,
                )
              )
            }
          }
          else -> {
            AcquisitionResult.Failed(
              AcquisitionFailure(
                category = FailureCategory.INVALID_OR_CORRUPT_PDF,
                title = "Not a valid PDF document",
                explanation = "The server responded with unrecognized binary content (${dl.contentType ?: "unknown type"}) rather than a valid PDF.",
                sourceUrlForBrowser = url,
                canOfferVirtualPrinter = true,
                canOfferDocumentBrowser = true,
              )
            )
          }
        }
      }
    }
  }

  private suspend fun handleStagedFile(
    staged: StagedStreamInput,
    subject: String?,
    operationDir: File,
    settings: QuickPdfSettings,
    method: AcquisitionMethod,
    onStatus: (String) -> Unit,
  ): AcquisitionResult {
    return when (staged.detectedType) {
      DetectedContentType.PDF -> AcquisitionResult.ReadyPdf(
        stagedPdfFile = staged.stagedFile,
        method = method,
        sharedDisplayName = staged.displayName ?: subject,
        isNewlyGeneratedPdf = false,
      )
      DetectedContentType.IMAGE_JPEG,
      DetectedContentType.IMAGE_PNG,
      DetectedContentType.IMAGE_WEBP -> {
        onStatus("Converting image to PDF…")
        val outPdf = tempFileManager.createTempFile(operationDir, "data_img", ".pdf")
        runCatching {
          ImageToPdfEngine.convertImageFilesToPdf(listOf(staged.stagedFile), outPdf, settings)
          AcquisitionResult.ReadyPdf(
            stagedPdfFile = outPdf,
            method = method,
            sharedDisplayName = staged.displayName ?: subject,
            isNewlyGeneratedPdf = true,
          )
        }.getOrElse { err ->
          AcquisitionResult.Failed(
            AcquisitionFailure(
              category = FailureCategory.INVALID_OR_CORRUPT_PDF,
              title = "Image conversion failed",
              explanation = err.message ?: "Unable to convert image to PDF."
            )
          )
        }
      }
      DetectedContentType.HTML_DOCUMENT -> {
        onStatus("Converting HTML attachment to PDF…")
        val rawHtml = staged.stagedFile.readText(Charsets.UTF_8)
        val outPdf = tempFileManager.createTempFile(operationDir, "html_doc", ".pdf")
        runCatching {
          HtmlConversionEngine.convertHtmlToPdf(
            rawHtml = rawHtml,
            documentTitle = staged.displayName ?: subject,
            sourceLabel = null,
            outputFile = outPdf,
            settings = settings,
          )
          AcquisitionResult.ReadyPdf(
            stagedPdfFile = outPdf,
            method = method,
            sharedDisplayName = staged.displayName,
            webpageTitle = DocumentTypeDetector.extractHtmlTitle(rawHtml) ?: subject,
            isNewlyGeneratedPdf = true,
          )
        }.getOrElse { err ->
          AcquisitionResult.Failed(
            AcquisitionFailure(
              category = FailureCategory.UNSUPPORTED_INPUT,
              title = "HTML conversion failed",
              explanation = err.message ?: "HTML document contained no convertible content."
            )
          )
        }
      }
      DetectedContentType.PLAIN_TEXT -> {
        onStatus("Converting text attachment to PDF…")
        val rawText = staged.stagedFile.readText(Charsets.UTF_8)
        val outPdf = tempFileManager.createTempFile(operationDir, "txt_doc", ".pdf")
        runCatching {
          HtmlConversionEngine.convertFormattedTextToPdf(
            title = staged.displayName ?: subject ?: "Document",
            subtitle = null,
            bodyText = rawText,
            outputFile = outPdf,
            settings = settings,
          )
          AcquisitionResult.ReadyPdf(
            stagedPdfFile = outPdf,
            method = method,
            sharedDisplayName = staged.displayName ?: subject,
            isNewlyGeneratedPdf = true,
          )
        }.getOrElse { err ->
          AcquisitionResult.Failed(
            AcquisitionFailure(
              category = FailureCategory.UNSUPPORTED_INPUT,
              title = "Text conversion failed",
              explanation = err.message ?: "Text file is empty."
            )
          )
        }
      }
      else -> handleNonPdfStreamFailure(staged)
    }
  }

  private fun handleNonPdfStreamFailure(staged: StagedStreamInput): AcquisitionResult.Failed {
    return when (staged.detectedType) {
      DetectedContentType.HTML_LOGIN_OR_AUTH_PAGE -> AcquisitionResult.Failed(
        AcquisitionFailure(
          category = FailureCategory.AUTH_OR_LOGIN_REQUIRED,
          title = "Received a login page instead of PDF",
          explanation = "The shared file appears to be an HTML login screen rather than an actual PDF document.",
          canOfferVirtualPrinter = true,
          canOfferDocumentBrowser = true,
        )
      )
      DetectedContentType.HTML_CAPTCHA_PAGE -> AcquisitionResult.Failed(
        AcquisitionFailure(
          category = FailureCategory.CAPTCHA_DETECTED,
          title = "Received a CAPTCHA page instead of PDF",
          explanation = "The shared file contains a security challenge rather than a valid PDF document.",
          canOfferVirtualPrinter = true,
          canOfferDocumentBrowser = true,
        )
      )
      DetectedContentType.HTML_ERROR_PAGE -> AcquisitionResult.Failed(
        AcquisitionFailure(
          category = FailureCategory.INVALID_OR_CORRUPT_PDF,
          title = "Received an error page instead of PDF",
          explanation = "The shared file is an HTML error page, not a valid PDF document.",
          canOfferVirtualPrinter = true,
        )
      )
      else -> AcquisitionResult.Failed(
        AcquisitionFailure(
          category = FailureCategory.INVALID_OR_CORRUPT_PDF,
          title = "Invalid or unsupported document",
          explanation = "The received file (${staged.declaredMimeType ?: "unknown type"}) does not contain a valid PDF, HTML, text, or image structure."
        )
      )
    }
  }
}
