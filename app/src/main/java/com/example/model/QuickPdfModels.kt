package com.example.model

/**
 * Operation mode controlling user interaction when QuickPDF receives shared content.
 */
enum class OperationMode(val label: String, val summary: String) {
  INSTANT_SAVE(
    label = "Instant Save",
    summary = "Automatically save to Downloads and return to source app with no extra prompts"
  ),
  QUICK_SETTINGS(
    label = "Quick Settings",
    summary = "Show compact bottom sheet for filename, size, orientation, quality, and destination"
  ),
  ALWAYS_ASK(
    label = "Always Ask",
    summary = "Prompt only for the specific options you choose before saving"
  ),
  ORIGINAL_DOCUMENT(
    label = "Original Document",
    summary = "Preserve exact original PDF bytes with SHA-256 verification and zero re-encoding"
  ),
}

/**
 * Standard ISO/North American paper sizes plus original & custom dimensions (in PDF points, 1 pt = 1/72 in).
 */
enum class PaperSize(
  val label: String,
  val widthPt: Float,
  val heightPt: Float,
) {
  ORIGINAL("Original", 0f, 0f),
  A0("A0 (841 × 1189 mm)", 2383.94f, 3370.39f),
  A1("A1 (594 × 841 mm)", 1683.78f, 2383.94f),
  A2("A2 (420 × 594 mm)", 1190.55f, 1683.78f),
  A3("A3 (297 × 420 mm)", 841.89f, 1190.55f),
  A4("A4 (210 × 297 mm)", 595.28f, 841.89f),
  A5("A5 (148 × 210 mm)", 419.53f, 595.28f),
  A6("A6 (105 × 148 mm)", 297.64f, 419.53f),
  LETTER("Letter (8.5 × 11 in)", 612f, 792f),
  LEGAL("Legal (8.5 × 14 in)", 612f, 1008f),
  TABLOID("Tabloid (11 × 17 in)", 792f, 1224f),
  CUSTOM("Custom", 595.28f, 841.89f),
}

enum class DimensionUnit(val label: String, val toPointsFactor: Float) {
  MILLIMETERS("mm", 72f / 25.4f),
  CENTIMETERS("cm", 72f / 2.54f),
  INCHES("in", 72f),
}

enum class PageOrientation(val label: String) {
  PORTRAIT("Portrait"),
  LANDSCAPE("Landscape"),
  AUTOMATIC("Automatic"),
  PRESERVE_ORIGINAL("Preserve original"),
}

enum class ScalingMode(val label: String) {
  FIT_TO_PAGE("Fit to page"),
  SHRINK_OVERSIZED_ONLY("Shrink oversized only"),
  ACTUAL_SIZE("Actual size"),
  CUSTOM_PERCENTAGE("Custom percentage"),
}

enum class MarginMode(val label: String, val points: Float) {
  NONE("No margins", 0f),
  AUTOMATIC("Automatic (10 mm)", 28.35f),
  CUSTOM("Custom", 28.35f),
}

enum class QualityPreset(val label: String, val dpi: Int, val jpegQuality: Int) {
  ORIGINAL("Original", 300, 95),
  HIGH("High", 300, 90),
  BALANCED("Balanced", 200, 80),
  SMALL_FILE("Small file size", 150, 68),
  CUSTOM("Custom", 300, 88),
}

enum class ColorMode(val label: String) {
  ORIGINAL("Original color"),
  GRAYSCALE("Grayscale"),
  BLACK_AND_WHITE("Black and white"),
}

enum class StorageDestination(val label: String, val relativePath: String) {
  DOWNLOADS("Downloads", "Download/"),
  DOWNLOADS_QUICKPDF("Download/QuickPDF", "Download/QuickPDF/"),
  CUSTOM_DIRECTORY("Custom directory", "Custom"),
}

enum class DuplicatePolicy(val label: String, val description: String) {
  KEEP_BOTH("Keep both", "Append (1), (2), etc. Never overwrite existing files"),
  SKIP_IDENTICAL("Skip identical", "Skip saving if an identical SHA-256 PDF already exists in history"),
  NOTIFY_DUPLICATE("Notify duplicate", "Save a new copy and alert that an identical file exists"),
  ASK_BEFORE_REPLACING("Ask before replacing", "Prompt before replacing a user-authorized duplicate"),
}

enum class FilenameTemplate(val label: String, val pattern: String) {
  AUTOMATIC("Automatic", "{title}"),
  TITLE_DATE("Title + Date", "{title}_{date}"),
  TITLE_DATETIME("Title + Date & Time", "{title}_{datetime}"),
  DOMAIN_DATE("Domain + Date", "{domain}_{date}"),
}

enum class DateFormatOption(val label: String, val pattern: String) {
  YYYYMMDD("20261205", "yyyyMMdd"),
  YYYY_MM_DD("2026-12-05", "yyyy-MM-dd"),
  DD_MM_YYYY("05-12-2026", "dd-MM-yyyy"),
}

enum class ThemeMode(val label: String) {
  SYSTEM("System"),
  LIGHT("Light"),
  DARK("Dark"),
}

enum class SettingsPreset(val label: String, val summary: String) {
  GOVERNMENT_APPLICATION(
    "Government Application",
    "A4 Portrait • High quality • Official Document Protection ON"
  ),
  OFFICIAL_CERTIFICATE(
    "Official Certificate",
    "Original Document mode • Byte-for-byte SHA-256 preservation"
  ),
  WEBPAGE(
    "Webpage",
    "A4 Portrait • Automatic pagination • Automatic margins"
  ),
  LANDSCAPE_DOCUMENT(
    "Landscape Document",
    "A4 Landscape • Fit to page • High quality"
  ),
  SMALL_PDF(
    "Small PDF",
    "A4 Portrait • Balanced 200 DPI compression"
  ),
  CUSTOM(
    "Custom",
    "User-defined settings"
  ),
}

data class AlwaysAskConfig(
  val askFilename: Boolean = true,
  val askPageSize: Boolean = true,
  val askOrientation: Boolean = true,
  val askMargins: Boolean = false,
  val askScaling: Boolean = false,
  val askPageRange: Boolean = false,
  val askQuality: Boolean = false,
  val askDestination: Boolean = false,
  val showPreview: Boolean = false,
)

data class QuickPdfSettings(
  val operationMode: OperationMode = OperationMode.INSTANT_SAVE,
  val returnToSourceApp: Boolean = true,
  val paperSize: PaperSize = PaperSize.A4,
  val customWidth: Float = 210f,
  val customHeight: Float = 297f,
  val customDimensionUnit: DimensionUnit = DimensionUnit.MILLIMETERS,
  val orientation: PageOrientation = PageOrientation.PORTRAIT,
  val scalingMode: ScalingMode = ScalingMode.FIT_TO_PAGE,
  val customScalePercent: Int = 100,
  val marginMode: MarginMode = MarginMode.AUTOMATIC,
  val customMarginMm: Float = 10f,
  val centerHorizontally: Boolean = true,
  val centerVertically: Boolean = true,
  val pageRotationDegrees: Int = 0,
  val pageRangeSpec: String = "",
  val qualityPreset: QualityPreset = QualityPreset.HIGH,
  val customDpi: Int = 300,
  val colorMode: ColorMode = ColorMode.ORIGINAL,
  val officialDocumentProtection: Boolean = true,
  val storageDestination: StorageDestination = StorageDestination.DOWNLOADS,
  val customDirectoryUri: String = "",
  val customDirectoryLabel: String = "",
  val filenameTemplate: FilenameTemplate = FilenameTemplate.AUTOMATIC,
  val dateFormat: DateFormatOption = DateFormatOption.YYYYMMDD,
  val duplicatePolicy: DuplicatePolicy = DuplicatePolicy.KEEP_BOTH,
  val sha256DuplicateDetection: Boolean = true,
  val previewBeforeSaving: Boolean = false,
  val successNotificationEnabled: Boolean = true,
  val failureNotificationEnabled: Boolean = true,
  val lockScreenPrivacy: Boolean = true,
  val hideDocumentDetailsInNotif: Boolean = false,
  val genericSuccessNotification: Boolean = false,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val dynamicColors: Boolean = true,
  val saveHistory: Boolean = true,
  val browserPrivateMode: Boolean = false,
  val activePreset: SettingsPreset = SettingsPreset.GOVERNMENT_APPLICATION,
  val alwaysAskConfig: AlwaysAskConfig = AlwaysAskConfig(),
) {
  /**
   * Computes target page dimensions in PDF points (1 pt = 1/72 inch), clamped to safe bounds.
   */
  fun resolvedTargetPageSizePt(): Pair<Float, Float> {
    if (paperSize == PaperSize.ORIGINAL) return 0f to 0f
    val rawW = if (paperSize == PaperSize.CUSTOM) {
      customWidth * customDimensionUnit.toPointsFactor
    } else {
      paperSize.widthPt
    }
    val rawH = if (paperSize == PaperSize.CUSTOM) {
      customHeight * customDimensionUnit.toPointsFactor
    } else {
      paperSize.heightPt
    }
    val minPt = 72f // 1 inch minimum safe page dimension
    val maxPt = 14400f // PDF specification limit (200 inches)
    val clampedW = rawW.coerceIn(minPt, maxPt)
    val clampedH = rawH.coerceIn(minPt, maxPt)
    return when (orientation) {
      PageOrientation.PORTRAIT -> minOf(clampedW, clampedH) to maxOf(clampedW, clampedH)
      PageOrientation.LANDSCAPE -> maxOf(clampedW, clampedH) to minOf(clampedW, clampedH)
      PageOrientation.AUTOMATIC, PageOrientation.PRESERVE_ORIGINAL -> clampedW to clampedH
    }
  }

  fun resolvedMarginPt(): Float = when (marginMode) {
    MarginMode.NONE -> 0f
    MarginMode.AUTOMATIC -> MarginMode.AUTOMATIC.points
    MarginMode.CUSTOM -> (customMarginMm.coerceIn(0f, 60f) * DimensionUnit.MILLIMETERS.toPointsFactor)
  }

  fun resolvedDpi(): Int = when (qualityPreset) {
    QualityPreset.CUSTOM -> customDpi.coerceIn(150, 600)
    else -> qualityPreset.dpi
  }
}

/**
 * Explicit lifecycle states for every QuickPDF document acquisition/conversion operation.
 */
enum class OperationState(val displayText: String) {
  RECEIVED("Request received"),
  VALIDATING("Validating input"),
  ACQUIRING("Acquiring document"),
  PROCESSING("Processing PDF"),
  SAVING("Saving to storage"),
  VERIFYING("Verifying saved PDF"),
  COMPLETED("Saved successfully"),
  FAILED("Acquisition failed"),
  CANCELLED("Cancelled"),
}

enum class AcquisitionMethod(val label: String) {
  METHOD_A_DIRECT_PDF("Direct PDF Stream"),
  METHOD_B_DIRECT_URL("Direct HTTPS PDF URL"),
  METHOD_C_HTML_WEBPAGE("Webpage to PDF"),
  METHOD_D_SHARED_CONTENT("Shared HTML / Text / Data URL"),
  METHOD_E_DOCUMENT_BROWSER("QuickPDF Document Browser"),
  METHOD_F_VIRTUAL_PRINTER("Virtual PDF Printer"),
  METHOD_H_IMAGES_TO_PDF("Images to PDF"),
  UNKNOWN("Unknown"),
}

data class PdfPageGeometry(
  val pageIndex: Int,
  val widthPt: Float,
  val heightPt: Float,
)

data class PdfAnalysis(
  val isValidPdfHeader: Boolean,
  val hasEofMarker: Boolean,
  val isEncrypted: Boolean,
  val hasDigitalSignature: Boolean,
  val hasInteractiveForm: Boolean,
  val hasAnnotations: Boolean,
  val hasHyperlinks: Boolean,
  val pageCount: Int,
  val pageGeometries: List<PdfPageGeometry>,
  val title: String?,
  val author: String?,
  val creator: String?,
  val producer: String?,
  val fileSizeBytes: Long,
  val sha256: String,
  val rendererVerified: Boolean,
  val possibleBlankPages: List<Int> = emptyList(),
  val errorReason: String? = null,
) {
  val hasMixedPageSizes: Boolean
    get() {
      if (pageGeometries.size <= 1) return false
      val first = pageGeometries.first()
      return pageGeometries.any {
        kotlin.math.abs(it.widthPt - first.widthPt) > 4f ||
          kotlin.math.abs(it.heightPt - first.heightPt) > 4f
      }
    }

  val hasMixedOrientations: Boolean
    get() {
      if (pageGeometries.size <= 1) return false
      val firstLandscape = pageGeometries.first().widthPt > pageGeometries.first().heightPt
      return pageGeometries.any { (it.widthPt > it.heightPt) != firstLandscape }
    }
}

data class SavedDocumentResult(
  val historyId: Long,
  val displayName: String,
  val contentUri: String,
  val destinationLabel: String,
  val pageCount: Int,
  val fileSizeBytes: Long,
  val sha256: String,
  val acquisitionMethod: AcquisitionMethod,
  val preservedOriginalBytes: Boolean,
  val protectionNote: String?,
  val isDuplicateDetected: Boolean,
  val skippedAsIdentical: Boolean,
  val warningMessage: String?,
)

enum class FailureCategory {
  CHROME_BLOB_OR_SESSION,
  AUTH_OR_LOGIN_REQUIRED,
  CAPTCHA_DETECTED,
  NETWORK_UNAVAILABLE,
  NETWORK_ERROR,
  TLS_SECURITY_ERROR,
  INVALID_OR_CORRUPT_PDF,
  UNSUPPORTED_INPUT,
  STORAGE_ERROR,
  SIZE_LIMIT_EXCEEDED,
  CANCELLED,
}

data class AcquisitionFailure(
  val category: FailureCategory,
  val title: String,
  val explanation: String,
  val sourceUrlForBrowser: String? = null,
  val canOfferVirtualPrinter: Boolean = false,
  val canOfferDocumentBrowser: Boolean = false,
  val canOfferRetry: Boolean = false,
  val canOfferTextToPdf: Boolean = false,
  val rawTextCandidate: String? = null,
)

data class ActiveJobUiState(
  val jobId: String,
  val state: OperationState,
  val statusMessage: String,
  val progressIndeterminate: Boolean = true,
  val progressFraction: Float = 0f,
  val result: SavedDocumentResult? = null,
  val failure: AcquisitionFailure? = null,
  val isFromShareIntent: Boolean = false,
)

data class ConversionOverrides(
  val customFilename: String? = null,
  val paperSize: PaperSize? = null,
  val orientation: PageOrientation? = null,
  val marginMode: MarginMode? = null,
  val scalingMode: ScalingMode? = null,
  val pageRangeSpec: String? = null,
  val qualityPreset: QualityPreset? = null,
  val colorMode: ColorMode? = null,
  val storageDestination: StorageDestination? = null,
  val previewBeforeSaving: Boolean? = null,
  val rememberSettings: Boolean = false,
  val bypassProtectionConfirmed: Boolean = false,
  val replaceExistingUri: String? = null,
)
