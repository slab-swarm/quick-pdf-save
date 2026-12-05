package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AlwaysAskConfig
import com.example.model.ColorMode
import com.example.model.DateFormatOption
import com.example.model.DimensionUnit
import com.example.model.DuplicatePolicy
import com.example.model.FilenameTemplate
import com.example.model.MarginMode
import com.example.model.OperationMode
import com.example.model.PageOrientation
import com.example.model.PaperSize
import com.example.model.QualityPreset
import com.example.model.QuickPdfSettings
import com.example.model.ScalingMode
import com.example.model.SettingsPreset
import com.example.model.StorageDestination
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.quickPdfDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "quickpdf_settings"
)

class SettingsRepository(private val context: Context) {

  private object Keys {
    val OPERATION_MODE = stringPreferencesKey("operation_mode")
    val RETURN_TO_SOURCE = booleanPreferencesKey("return_to_source")
    val PAPER_SIZE = stringPreferencesKey("paper_size")
    val CUSTOM_WIDTH = floatPreferencesKey("custom_width")
    val CUSTOM_HEIGHT = floatPreferencesKey("custom_height")
    val CUSTOM_DIM_UNIT = stringPreferencesKey("custom_dim_unit")
    val ORIENTATION = stringPreferencesKey("orientation")
    val SCALING_MODE = stringPreferencesKey("scaling_mode")
    val CUSTOM_SCALE_PCT = intPreferencesKey("custom_scale_pct")
    val MARGIN_MODE = stringPreferencesKey("margin_mode")
    val CUSTOM_MARGIN_MM = floatPreferencesKey("custom_margin_mm")
    val CENTER_H = booleanPreferencesKey("center_h")
    val CENTER_V = booleanPreferencesKey("center_v")
    val PAGE_ROTATION = intPreferencesKey("page_rotation")
    val PAGE_RANGE = stringPreferencesKey("page_range")
    val QUALITY_PRESET = stringPreferencesKey("quality_preset")
    val CUSTOM_DPI = intPreferencesKey("custom_dpi")
    val COLOR_MODE = stringPreferencesKey("color_mode")
    val OFFICIAL_DOC_PROTECTION = booleanPreferencesKey("official_doc_protection")
    val STORAGE_DESTINATION = stringPreferencesKey("storage_destination")
    val CUSTOM_DIR_URI = stringPreferencesKey("custom_dir_uri")
    val CUSTOM_DIR_LABEL = stringPreferencesKey("custom_dir_label")
    val FILENAME_TEMPLATE = stringPreferencesKey("filename_template")
    val DATE_FORMAT = stringPreferencesKey("date_format")
    val DUPLICATE_POLICY = stringPreferencesKey("duplicate_policy")
    val SHA256_DUPLICATE = booleanPreferencesKey("sha256_duplicate")
    val PREVIEW_BEFORE_SAVING = booleanPreferencesKey("preview_before_saving")
    val SUCCESS_NOTIF = booleanPreferencesKey("success_notif")
    val FAILURE_NOTIF = booleanPreferencesKey("failure_notif")
    val LOCK_SCREEN_PRIVACY = booleanPreferencesKey("lock_screen_privacy")
    val HIDE_DETAILS_NOTIF = booleanPreferencesKey("hide_details_notif")
    val GENERIC_SUCCESS_NOTIF = booleanPreferencesKey("generic_success_notif")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
    val SAVE_HISTORY = booleanPreferencesKey("save_history")
    val BROWSER_PRIVATE_MODE = booleanPreferencesKey("browser_private_mode")
    val ACTIVE_PRESET = stringPreferencesKey("active_preset")

    val ASK_FILENAME = booleanPreferencesKey("ask_filename")
    val ASK_PAGE_SIZE = booleanPreferencesKey("ask_page_size")
    val ASK_ORIENTATION = booleanPreferencesKey("ask_orientation")
    val ASK_MARGINS = booleanPreferencesKey("ask_margins")
    val ASK_SCALING = booleanPreferencesKey("ask_scaling")
    val ASK_PAGE_RANGE = booleanPreferencesKey("ask_page_range")
    val ASK_QUALITY = booleanPreferencesKey("ask_quality")
    val ASK_DESTINATION = booleanPreferencesKey("ask_destination")
    val ASK_SHOW_PREVIEW = booleanPreferencesKey("ask_show_preview")
  }

  val settingsFlow: Flow<QuickPdfSettings> = context.quickPdfDataStore.data.map { prefs ->
    QuickPdfSettings(
      operationMode = enumOrDefault(prefs[Keys.OPERATION_MODE], OperationMode.INSTANT_SAVE),
      returnToSourceApp = prefs[Keys.RETURN_TO_SOURCE] ?: true,
      paperSize = enumOrDefault(prefs[Keys.PAPER_SIZE], PaperSize.A4),
      customWidth = prefs[Keys.CUSTOM_WIDTH] ?: 210f,
      customHeight = prefs[Keys.CUSTOM_HEIGHT] ?: 297f,
      customDimensionUnit = enumOrDefault(prefs[Keys.CUSTOM_DIM_UNIT], DimensionUnit.MILLIMETERS),
      orientation = enumOrDefault(prefs[Keys.ORIENTATION], PageOrientation.PORTRAIT),
      scalingMode = enumOrDefault(prefs[Keys.SCALING_MODE], ScalingMode.FIT_TO_PAGE),
      customScalePercent = (prefs[Keys.CUSTOM_SCALE_PCT] ?: 100).coerceIn(25, 200),
      marginMode = enumOrDefault(prefs[Keys.MARGIN_MODE], MarginMode.AUTOMATIC),
      customMarginMm = (prefs[Keys.CUSTOM_MARGIN_MM] ?: 10f).coerceIn(0f, 60f),
      centerHorizontally = prefs[Keys.CENTER_H] ?: true,
      centerVertically = prefs[Keys.CENTER_V] ?: true,
      pageRotationDegrees = prefs[Keys.PAGE_ROTATION] ?: 0,
      pageRangeSpec = prefs[Keys.PAGE_RANGE] ?: "",
      qualityPreset = enumOrDefault(prefs[Keys.QUALITY_PRESET], QualityPreset.HIGH),
      customDpi = (prefs[Keys.CUSTOM_DPI] ?: 300).coerceIn(150, 600),
      colorMode = enumOrDefault(prefs[Keys.COLOR_MODE], ColorMode.ORIGINAL),
      officialDocumentProtection = prefs[Keys.OFFICIAL_DOC_PROTECTION] ?: true,
      storageDestination = enumOrDefault(prefs[Keys.STORAGE_DESTINATION], StorageDestination.DOWNLOADS),
      customDirectoryUri = prefs[Keys.CUSTOM_DIR_URI] ?: "",
      customDirectoryLabel = prefs[Keys.CUSTOM_DIR_LABEL] ?: "",
      filenameTemplate = enumOrDefault(prefs[Keys.FILENAME_TEMPLATE], FilenameTemplate.AUTOMATIC),
      dateFormat = enumOrDefault(prefs[Keys.DATE_FORMAT], DateFormatOption.YYYYMMDD),
      duplicatePolicy = enumOrDefault(prefs[Keys.DUPLICATE_POLICY], DuplicatePolicy.KEEP_BOTH),
      sha256DuplicateDetection = prefs[Keys.SHA256_DUPLICATE] ?: true,
      previewBeforeSaving = prefs[Keys.PREVIEW_BEFORE_SAVING] ?: false,
      successNotificationEnabled = prefs[Keys.SUCCESS_NOTIF] ?: true,
      failureNotificationEnabled = prefs[Keys.FAILURE_NOTIF] ?: true,
      lockScreenPrivacy = prefs[Keys.LOCK_SCREEN_PRIVACY] ?: true,
      hideDocumentDetailsInNotif = prefs[Keys.HIDE_DETAILS_NOTIF] ?: false,
      genericSuccessNotification = prefs[Keys.GENERIC_SUCCESS_NOTIF] ?: false,
      themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.SYSTEM),
      dynamicColors = prefs[Keys.DYNAMIC_COLORS] ?: true,
      saveHistory = prefs[Keys.SAVE_HISTORY] ?: true,
      browserPrivateMode = prefs[Keys.BROWSER_PRIVATE_MODE] ?: false,
      activePreset = enumOrDefault(prefs[Keys.ACTIVE_PRESET], SettingsPreset.GOVERNMENT_APPLICATION),
      alwaysAskConfig = AlwaysAskConfig(
        askFilename = prefs[Keys.ASK_FILENAME] ?: true,
        askPageSize = prefs[Keys.ASK_PAGE_SIZE] ?: true,
        askOrientation = prefs[Keys.ASK_ORIENTATION] ?: true,
        askMargins = prefs[Keys.ASK_MARGINS] ?: false,
        askScaling = prefs[Keys.ASK_SCALING] ?: false,
        askPageRange = prefs[Keys.ASK_PAGE_RANGE] ?: false,
        askQuality = prefs[Keys.ASK_QUALITY] ?: false,
        askDestination = prefs[Keys.ASK_DESTINATION] ?: false,
        showPreview = prefs[Keys.ASK_SHOW_PREVIEW] ?: false,
      )
    )
  }

  suspend fun getCurrentSettings(): QuickPdfSettings = settingsFlow.first()

  suspend fun updateSettings(transform: (QuickPdfSettings) -> QuickPdfSettings) {
    val current = getCurrentSettings()
    val updated = transform(current)
    writeSettings(updated)
  }

  suspend fun applyPreset(preset: SettingsPreset) {
    updateSettings { current ->
      when (preset) {
        SettingsPreset.GOVERNMENT_APPLICATION -> current.copy(
          operationMode = OperationMode.INSTANT_SAVE,
          paperSize = PaperSize.A4,
          orientation = PageOrientation.PORTRAIT,
          scalingMode = ScalingMode.FIT_TO_PAGE,
          marginMode = MarginMode.AUTOMATIC,
          qualityPreset = QualityPreset.HIGH,
          colorMode = ColorMode.ORIGINAL,
          officialDocumentProtection = true,
          activePreset = preset
        )
        SettingsPreset.OFFICIAL_CERTIFICATE -> current.copy(
          operationMode = OperationMode.ORIGINAL_DOCUMENT,
          paperSize = PaperSize.ORIGINAL,
          orientation = PageOrientation.PRESERVE_ORIGINAL,
          qualityPreset = QualityPreset.ORIGINAL,
          colorMode = ColorMode.ORIGINAL,
          officialDocumentProtection = true,
          activePreset = preset
        )
        SettingsPreset.WEBPAGE -> current.copy(
          paperSize = PaperSize.A4,
          orientation = PageOrientation.PORTRAIT,
          scalingMode = ScalingMode.FIT_TO_PAGE,
          marginMode = MarginMode.AUTOMATIC,
          qualityPreset = QualityPreset.HIGH,
          colorMode = ColorMode.ORIGINAL,
          activePreset = preset
        )
        SettingsPreset.LANDSCAPE_DOCUMENT -> current.copy(
          paperSize = PaperSize.A4,
          orientation = PageOrientation.LANDSCAPE,
          scalingMode = ScalingMode.FIT_TO_PAGE,
          marginMode = MarginMode.AUTOMATIC,
          qualityPreset = QualityPreset.HIGH,
          activePreset = preset
        )
        SettingsPreset.SMALL_PDF -> current.copy(
          paperSize = PaperSize.A4,
          orientation = PageOrientation.PORTRAIT,
          scalingMode = ScalingMode.FIT_TO_PAGE,
          qualityPreset = QualityPreset.BALANCED,
          activePreset = preset
        )
        SettingsPreset.CUSTOM -> current.copy(activePreset = preset)
      }
    }
  }

  suspend fun resetToDefaults() {
    writeSettings(QuickPdfSettings())
  }

  /**
   * Exports only non-sensitive settings (never exports directory URIs, history, or tokens).
   */
  suspend fun exportNonSensitiveSettingsJson(): String {
    val s = getCurrentSettings()
    return JSONObject().apply {
      put("schemaVersion", 1)
      put("app", "QuickPDF")
      put("operationMode", s.operationMode.name)
      put("returnToSourceApp", s.returnToSourceApp)
      put("paperSize", s.paperSize.name)
      put("customWidth", s.customWidth.toDouble())
      put("customHeight", s.customHeight.toDouble())
      put("customDimensionUnit", s.customDimensionUnit.name)
      put("orientation", s.orientation.name)
      put("scalingMode", s.scalingMode.name)
      put("customScalePercent", s.customScalePercent)
      put("marginMode", s.marginMode.name)
      put("customMarginMm", s.customMarginMm.toDouble())
      put("centerHorizontally", s.centerHorizontally)
      put("centerVertically", s.centerVertically)
      put("pageRotationDegrees", s.pageRotationDegrees)
      put("qualityPreset", s.qualityPreset.name)
      put("customDpi", s.customDpi)
      put("colorMode", s.colorMode.name)
      put("officialDocumentProtection", s.officialDocumentProtection)
      put("filenameTemplate", s.filenameTemplate.name)
      put("dateFormat", s.dateFormat.name)
      put("duplicatePolicy", s.duplicatePolicy.name)
      put("sha256DuplicateDetection", s.sha256DuplicateDetection)
      put("previewBeforeSaving", s.previewBeforeSaving)
      put("successNotificationEnabled", s.successNotificationEnabled)
      put("failureNotificationEnabled", s.failureNotificationEnabled)
      put("lockScreenPrivacy", s.lockScreenPrivacy)
      put("hideDocumentDetailsInNotif", s.hideDocumentDetailsInNotif)
      put("genericSuccessNotification", s.genericSuccessNotification)
      put("themeMode", s.themeMode.name)
      put("dynamicColors", s.dynamicColors)
      put("saveHistory", s.saveHistory)
      put("browserPrivateMode", s.browserPrivateMode)
      put("activePreset", s.activePreset.name)
    }.toString(2)
  }

  /**
   * Imports validated non-sensitive settings JSON safely.
   */
  suspend fun importNonSensitiveSettingsJson(jsonText: String): Result<Unit> = runCatching {
    require(jsonText.length <= 16_384) { "Settings file exceeds safe size limit." }
    val obj = JSONObject(jsonText)
    require(obj.optString("app") == "QuickPDF") { "Not a valid QuickPDF settings file." }
    updateSettings { cur ->
      cur.copy(
        operationMode = enumOrDefault(obj.optString("operationMode"), cur.operationMode),
        returnToSourceApp = obj.optBoolean("returnToSourceApp", cur.returnToSourceApp),
        paperSize = enumOrDefault(obj.optString("paperSize"), cur.paperSize),
        customWidth = obj.optDouble("customWidth", cur.customWidth.toDouble()).toFloat().coerceIn(20f, 3000f),
        customHeight = obj.optDouble("customHeight", cur.customHeight.toDouble()).toFloat().coerceIn(20f, 3000f),
        customDimensionUnit = enumOrDefault(obj.optString("customDimensionUnit"), cur.customDimensionUnit),
        orientation = enumOrDefault(obj.optString("orientation"), cur.orientation),
        scalingMode = enumOrDefault(obj.optString("scalingMode"), cur.scalingMode),
        customScalePercent = obj.optInt("customScalePercent", cur.customScalePercent).coerceIn(25, 200),
        marginMode = enumOrDefault(obj.optString("marginMode"), cur.marginMode),
        customMarginMm = obj.optDouble("customMarginMm", cur.customMarginMm.toDouble()).toFloat().coerceIn(0f, 60f),
        centerHorizontally = obj.optBoolean("centerHorizontally", cur.centerHorizontally),
        centerVertically = obj.optBoolean("centerVertically", cur.centerVertically),
        pageRotationDegrees = obj.optInt("pageRotationDegrees", cur.pageRotationDegrees).let {
          if (it in setOf(0, 90, 180, 270)) it else 0
        },
        qualityPreset = enumOrDefault(obj.optString("qualityPreset"), cur.qualityPreset),
        customDpi = obj.optInt("customDpi", cur.customDpi).coerceIn(150, 600),
        colorMode = enumOrDefault(obj.optString("colorMode"), cur.colorMode),
        officialDocumentProtection = obj.optBoolean("officialDocumentProtection", cur.officialDocumentProtection),
        filenameTemplate = enumOrDefault(obj.optString("filenameTemplate"), cur.filenameTemplate),
        dateFormat = enumOrDefault(obj.optString("dateFormat"), cur.dateFormat),
        duplicatePolicy = enumOrDefault(obj.optString("duplicatePolicy"), cur.duplicatePolicy),
        sha256DuplicateDetection = obj.optBoolean("sha256DuplicateDetection", cur.sha256DuplicateDetection),
        previewBeforeSaving = obj.optBoolean("previewBeforeSaving", cur.previewBeforeSaving),
        successNotificationEnabled = obj.optBoolean("successNotificationEnabled", cur.successNotificationEnabled),
        failureNotificationEnabled = obj.optBoolean("failureNotificationEnabled", cur.failureNotificationEnabled),
        lockScreenPrivacy = obj.optBoolean("lockScreenPrivacy", cur.lockScreenPrivacy),
        hideDocumentDetailsInNotif = obj.optBoolean("hideDocumentDetailsInNotif", cur.hideDocumentDetailsInNotif),
        genericSuccessNotification = obj.optBoolean("genericSuccessNotification", cur.genericSuccessNotification),
        themeMode = enumOrDefault(obj.optString("themeMode"), cur.themeMode),
        dynamicColors = obj.optBoolean("dynamicColors", cur.dynamicColors),
        saveHistory = obj.optBoolean("saveHistory", cur.saveHistory),
        browserPrivateMode = obj.optBoolean("browserPrivateMode", cur.browserPrivateMode),
        activePreset = enumOrDefault(obj.optString("activePreset"), SettingsPreset.CUSTOM),
      )
    }
  }

  private suspend fun writeSettings(s: QuickPdfSettings) {
    context.quickPdfDataStore.edit { p ->
      p[Keys.OPERATION_MODE] = s.operationMode.name
      p[Keys.RETURN_TO_SOURCE] = s.returnToSourceApp
      p[Keys.PAPER_SIZE] = s.paperSize.name
      p[Keys.CUSTOM_WIDTH] = s.customWidth
      p[Keys.CUSTOM_HEIGHT] = s.customHeight
      p[Keys.CUSTOM_DIM_UNIT] = s.customDimensionUnit.name
      p[Keys.ORIENTATION] = s.orientation.name
      p[Keys.SCALING_MODE] = s.scalingMode.name
      p[Keys.CUSTOM_SCALE_PCT] = s.customScalePercent
      p[Keys.MARGIN_MODE] = s.marginMode.name
      p[Keys.CUSTOM_MARGIN_MM] = s.customMarginMm
      p[Keys.CENTER_H] = s.centerHorizontally
      p[Keys.CENTER_V] = s.centerVertically
      p[Keys.PAGE_ROTATION] = s.pageRotationDegrees
      p[Keys.PAGE_RANGE] = s.pageRangeSpec
      p[Keys.QUALITY_PRESET] = s.qualityPreset.name
      p[Keys.CUSTOM_DPI] = s.customDpi
      p[Keys.COLOR_MODE] = s.colorMode.name
      p[Keys.OFFICIAL_DOC_PROTECTION] = s.officialDocumentProtection
      p[Keys.STORAGE_DESTINATION] = s.storageDestination.name
      p[Keys.CUSTOM_DIR_URI] = s.customDirectoryUri
      p[Keys.CUSTOM_DIR_LABEL] = s.customDirectoryLabel
      p[Keys.FILENAME_TEMPLATE] = s.filenameTemplate.name
      p[Keys.DATE_FORMAT] = s.dateFormat.name
      p[Keys.DUPLICATE_POLICY] = s.duplicatePolicy.name
      p[Keys.SHA256_DUPLICATE] = s.sha256DuplicateDetection
      p[Keys.PREVIEW_BEFORE_SAVING] = s.previewBeforeSaving
      p[Keys.SUCCESS_NOTIF] = s.successNotificationEnabled
      p[Keys.FAILURE_NOTIF] = s.failureNotificationEnabled
      p[Keys.LOCK_SCREEN_PRIVACY] = s.lockScreenPrivacy
      p[Keys.HIDE_DETAILS_NOTIF] = s.hideDocumentDetailsInNotif
      p[Keys.GENERIC_SUCCESS_NOTIF] = s.genericSuccessNotification
      p[Keys.THEME_MODE] = s.themeMode.name
      p[Keys.DYNAMIC_COLORS] = s.dynamicColors
      p[Keys.SAVE_HISTORY] = s.saveHistory
      p[Keys.BROWSER_PRIVATE_MODE] = s.browserPrivateMode
      p[Keys.ACTIVE_PRESET] = s.activePreset.name

      p[Keys.ASK_FILENAME] = s.alwaysAskConfig.askFilename
      p[Keys.ASK_PAGE_SIZE] = s.alwaysAskConfig.askPageSize
      p[Keys.ASK_ORIENTATION] = s.alwaysAskConfig.askOrientation
      p[Keys.ASK_MARGINS] = s.alwaysAskConfig.askMargins
      p[Keys.ASK_SCALING] = s.alwaysAskConfig.askScaling
      p[Keys.ASK_PAGE_RANGE] = s.alwaysAskConfig.askPageRange
      p[Keys.ASK_QUALITY] = s.alwaysAskConfig.askQuality
      p[Keys.ASK_DESTINATION] = s.alwaysAskConfig.askDestination
      p[Keys.ASK_SHOW_PREVIEW] = s.alwaysAskConfig.showPreview
    }
  }

  private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return enumValues<T>().firstOrNull { it.name == raw } ?: default
  }
}
