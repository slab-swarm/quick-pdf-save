package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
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
import com.example.notification.QuickPdfNotificationManager
import com.example.ui.viewmodel.InfoPageType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  settings: QuickPdfSettings,
  tempCacheSizeBytes: Long,
  hasNotificationPermission: Boolean,
  onUpdateSettings: ((QuickPdfSettings) -> QuickPdfSettings) -> Unit,
  onApplyPreset: (SettingsPreset) -> Unit,
  onPickCustomFolder: () -> Unit,
  onRequestNotificationPermission: () -> Unit,
  onOpenInfoPage: (InfoPageType) -> Unit,
  onClearHistory: () -> Unit,
  onClearTempFiles: () -> Unit,
  onClearBrowserData: () -> Unit,
  onExportSettings: () -> Unit,
  onImportSettings: () -> Unit,
) {
  var dialogPicker by remember { mutableStateOf<SettingsDialog?>(null) }
  var confirmClearHistory by remember { mutableStateOf(false) }
  var showCustomSizeDialog by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("Settings", style = MaterialTheme.typography.headlineSmall) },
      colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // DOWNLOAD BEHAVIOR
        item {
          SettingsSectionCard("DOWNLOAD BEHAVIOR") {
            SettingsValueRow(
              title = "Operation mode",
              subtitle = settings.operationMode.summary,
              value = settings.operationMode.label,
              onClick = { dialogPicker = SettingsDialog.OPERATION_MODE },
              testTag = "settings_operation_mode"
            )
            HorizontalDivider()
            SettingsSwitchRow(
              title = "Return to source app",
              subtitle = "Automatically return to Chrome after Instant Save finishes",
              checked = settings.returnToSourceApp,
              onCheckedChange = { v -> onUpdateSettings { it.copy(returnToSourceApp = v) } },
              testTag = "settings_return_to_source"
            )
            if (settings.operationMode == OperationMode.ALWAYS_ASK) {
              HorizontalDivider()
              Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                  text = "ALWAYS ASK PROMPTS",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary
                )
                val ask = settings.alwaysAskConfig
                AskCheckboxRow("Ask filename", ask.askFilename) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askFilename = c)) }
                }
                AskCheckboxRow("Ask page size", ask.askPageSize) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askPageSize = c)) }
                }
                AskCheckboxRow("Ask orientation", ask.askOrientation) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askOrientation = c)) }
                }
                AskCheckboxRow("Ask margins", ask.askMargins) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askMargins = c)) }
                }
                AskCheckboxRow("Ask scaling", ask.askScaling) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askScaling = c)) }
                }
                AskCheckboxRow("Ask page range", ask.askPageRange) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askPageRange = c)) }
                }
                AskCheckboxRow("Ask quality", ask.askQuality) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askQuality = c)) }
                }
                AskCheckboxRow("Ask destination", ask.askDestination) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(askDestination = c)) }
                }
                AskCheckboxRow("Show preview", ask.showPreview) { c ->
                  onUpdateSettings { it.copy(alwaysAskConfig = it.alwaysAskConfig.copy(showPreview = c)) }
                }
              }
            }
          }
        }

        // DOCUMENT SETTINGS
        item {
          SettingsSectionCard("DOCUMENT SETTINGS") {
            SettingsValueRow(
              title = "Preset",
              subtitle = settings.activePreset.summary,
              value = settings.activePreset.label,
              onClick = { dialogPicker = SettingsDialog.PRESET },
              testTag = "settings_preset"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Paper size",
              subtitle = if (settings.paperSize == PaperSize.CUSTOM) {
                "${settings.customWidth} × ${settings.customHeight} ${settings.customDimensionUnit.label}"
              } else {
                "Default A4 (210 × 297 mm / 595 × 842 pt)"
              },
              value = settings.paperSize.label,
              onClick = { dialogPicker = SettingsDialog.PAPER_SIZE },
              testTag = "settings_paper_size"
            )
            if (settings.paperSize == PaperSize.CUSTOM) {
              HorizontalDivider()
              SettingsValueRow(
                title = "Edit custom dimensions",
                subtitle = "Configure width, height, and unit (mm, cm, in)",
                value = "${settings.customWidth.toInt()}×${settings.customHeight.toInt()} ${settings.customDimensionUnit.label}",
                onClick = { showCustomSizeDialog = true }
              )
            }
            HorizontalDivider()
            SettingsValueRow(
              title = "Orientation",
              value = settings.orientation.label,
              onClick = { dialogPicker = SettingsDialog.ORIENTATION },
              testTag = "settings_orientation"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Quality & DPI",
              subtitle = "Vector PDFs are never rasterized unnecessarily",
              value = "${settings.qualityPreset.label} (${settings.resolvedDpi()} DPI)",
              onClick = { dialogPicker = SettingsDialog.QUALITY },
              testTag = "settings_quality"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Color mode",
              value = settings.colorMode.label,
              onClick = { dialogPicker = SettingsDialog.COLOR_MODE },
              testTag = "settings_color_mode"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Scaling",
              subtitle = "Aspect ratio is always preserved to protect QR/barcodes",
              value = settings.scalingMode.label,
              onClick = { dialogPicker = SettingsDialog.SCALING },
              testTag = "settings_scaling"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Margins",
              value = settings.marginMode.label,
              onClick = { dialogPicker = SettingsDialog.MARGINS },
              testTag = "settings_margins"
            )
            HorizontalDivider()
            SettingsSwitchRow(
              title = "Official Document Protection",
              subtitle = "Preserves signed, encrypted, and interactive government PDFs byte-for-byte",
              checked = settings.officialDocumentProtection,
              onCheckedChange = { v -> onUpdateSettings { it.copy(officialDocumentProtection = v) } },
              testTag = "settings_official_doc_protection"
            )
          }
        }

        // STORAGE
        item {
          SettingsSectionCard("STORAGE & NAMING") {
            SettingsValueRow(
              title = "Destination",
              subtitle = if (settings.storageDestination == StorageDestination.CUSTOM_DIRECTORY && settings.customDirectoryLabel.isNotBlank()) {
                "SAF Folder: ${settings.customDirectoryLabel}"
              } else {
                "Internal Storage/${settings.storageDestination.relativePath}"
              },
              value = settings.storageDestination.label,
              onClick = { dialogPicker = SettingsDialog.DESTINATION },
              testTag = "settings_destination"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Choose custom folder (SAF)",
              subtitle = "Authorize a specific folder without broad storage permissions",
              value = if (settings.customDirectoryLabel.isNotBlank()) settings.customDirectoryLabel else "Select",
              onClick = onPickCustomFolder,
              testTag = "settings_pick_saf_folder"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Filename template",
              value = settings.filenameTemplate.label,
              onClick = { dialogPicker = SettingsDialog.FILENAME_TEMPLATE },
              testTag = "settings_filename_template"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Date format",
              value = settings.dateFormat.label,
              onClick = { dialogPicker = SettingsDialog.DATE_FORMAT }
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Duplicate handling",
              subtitle = settings.duplicatePolicy.description,
              value = settings.duplicatePolicy.label,
              onClick = { dialogPicker = SettingsDialog.DUPLICATE_POLICY },
              testTag = "settings_duplicate_policy"
            )
            HorizontalDivider()
            SettingsSwitchRow(
              title = "SHA-256 duplicate detection",
              subtitle = "Compare file hashes to detect identical re-downloads",
              checked = settings.sha256DuplicateDetection,
              onCheckedChange = { v -> onUpdateSettings { it.copy(sha256DuplicateDetection = v) } }
            )
          }
        }

        // NOTIFICATIONS
        item {
          SettingsSectionCard("NOTIFICATIONS") {
            if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              SettingsValueRow(
                title = "Notification permission required",
                subtitle = "Grant permission to receive Open/Share/Rename alerts after saving",
                value = "Allow",
                onClick = onRequestNotificationPermission,
                testTag = "settings_request_notif_permission"
              )
              HorizontalDivider()
            }
            SettingsSwitchRow(
              title = "Success notifications",
              subtitle = "Show completion alert with Open, Share, and Rename actions",
              checked = settings.successNotificationEnabled,
              onCheckedChange = { v -> onUpdateSettings { it.copy(successNotificationEnabled = v) } },
              testTag = "settings_success_notif"
            )
            HorizontalDivider()
            SettingsSwitchRow(
              title = "Failure notifications",
              subtitle = "Alert when document acquisition or saving fails",
              checked = settings.failureNotificationEnabled,
              onCheckedChange = { v -> onUpdateSettings { it.copy(failureNotificationEnabled = v) } }
            )
            HorizontalDivider()
            SettingsSwitchRow(
              title = "Lock screen privacy",
              subtitle = "Hide filenames and page details on locked screen",
              checked = settings.lockScreenPrivacy,
              onCheckedChange = { v -> onUpdateSettings { it.copy(lockScreenPrivacy = v) } },
              testTag = "settings_lockscreen_privacy"
            )
            HorizontalDivider()
            SettingsSwitchRow(
              title = "Generic success notification",
              subtitle = "Never show document names inside notification text",
              checked = settings.genericSuccessNotification,
              onCheckedChange = { v -> onUpdateSettings { it.copy(genericSuccessNotification = v) } }
            )
          }
        }

        // APPEARANCE
        item {
          SettingsSectionCard("APPEARANCE") {
            SettingsValueRow(
              title = "Theme",
              value = settings.themeMode.label,
              onClick = { dialogPicker = SettingsDialog.THEME },
              testTag = "settings_theme"
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
              HorizontalDivider()
              SettingsSwitchRow(
                title = "Material You dynamic colors",
                subtitle = "Adapt accent palette to your Android wallpaper",
                checked = settings.dynamicColors,
                onCheckedChange = { v -> onUpdateSettings { it.copy(dynamicColors = v) } },
                testTag = "settings_dynamic_colors"
              )
            }
          }
        }

        // ADVANCED
        item {
          SettingsSectionCard("ADVANCED") {
            SettingsValueRow(
              title = "Virtual PDF Printer",
              subtitle = "Enable 'QuickPDF – Save to Downloads' in Android Print settings",
              value = "Setup",
              onClick = { onOpenInfoPage(InfoPageType.VIRTUAL_PRINTER_SETUP) },
              testTag = "settings_virtual_printer"
            )
            HorizontalDivider()
            SettingsSwitchRow(
              title = "Document Browser private session",
              subtitle = "Clear cookies automatically when leaving QuickPDF Browser",
              checked = settings.browserPrivateMode,
              onCheckedChange = { v -> onUpdateSettings { it.copy(browserPrivateMode = v) } }
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Export non-sensitive settings",
              subtitle = "Save preferences as JSON (excludes history and paths)",
              value = "Export",
              onClick = onExportSettings,
              testTag = "settings_export_json"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Import settings JSON",
              subtitle = "Restore previously exported QuickPDF preferences",
              value = "Import",
              onClick = onImportSettings,
              testTag = "settings_import_json"
            )
          }
        }

        // PRIVACY
        item {
          SettingsSectionCard("PRIVACY & LOCAL DATA") {
            SettingsSwitchRow(
              title = "Save local download history",
              subtitle = "Stored strictly on-device with cloud backup disabled",
              checked = settings.saveHistory,
              onCheckedChange = { v -> onUpdateSettings { it.copy(saveHistory = v) } },
              testTag = "settings_save_history"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Clear download history",
              subtitle = "Clears history list only; saved PDFs in Downloads remain untouched",
              value = "Clear",
              onClick = { confirmClearHistory = true },
              testTag = "settings_clear_history"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Clear temporary staging files",
              subtitle = "Current temporary cache: ${QuickPdfNotificationManager.formatBytes(tempCacheSizeBytes)}",
              value = "Clean",
              onClick = onClearTempFiles,
              testTag = "settings_clear_temp"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Clear Document Browser data",
              subtitle = "Removes all cookies, cache, and web storage from QuickPDF Browser",
              value = "Clear",
              onClick = onClearBrowserData,
              testTag = "settings_clear_browser_data"
            )
          }
        }

        // ABOUT
        item {
          SettingsSectionCard("ABOUT") {
            SettingsValueRow(
              title = "Version",
              subtitle = "com.quickpdf.android • 100% offline-capable & ad-free",
              value = BuildConfig.VERSION_NAME,
              onClick = {}
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Technical limitations",
              subtitle = "Chrome sessions, blob URLs, PrintService & Android 16 details",
              value = "View",
              onClick = { onOpenInfoPage(InfoPageType.TECHNICAL_LIMITATIONS) },
              testTag = "settings_technical_limitations"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Permissions & privacy",
              subtitle = "Zero telemetry, zero Firebase, zero cloud uploads",
              value = "View",
              onClick = { onOpenInfoPage(InfoPageType.PERMISSIONS) },
              testTag = "settings_permissions"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Open-source licenses",
              value = "View",
              onClick = { onOpenInfoPage(InfoPageType.LICENSES) },
              testTag = "settings_licenses"
            )
            HorizontalDivider()
            SettingsValueRow(
              title = "Help & guide",
              value = "View",
              onClick = { onOpenInfoPage(InfoPageType.HELP) },
              testTag = "settings_help"
            )
          }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
      }
    }
  }

  // Radio-choice dialog handler
  when (dialogPicker) {
    SettingsDialog.OPERATION_MODE -> RadioOptionDialog(
      title = "Operation mode",
      options = OperationMode.entries.map { Triple(it, it.label, it.summary) },
      selected = settings.operationMode,
      onSelect = { v -> onUpdateSettings { it.copy(operationMode = v) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.PRESET -> RadioOptionDialog(
      title = "Settings preset",
      options = SettingsPreset.entries.map { Triple(it, it.label, it.summary) },
      selected = settings.activePreset,
      onSelect = { v -> onApplyPreset(v); dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.PAPER_SIZE -> RadioOptionDialog(
      title = "Paper size",
      options = PaperSize.entries.map { Triple(it, it.label, null) },
      selected = settings.paperSize,
      onSelect = { v ->
        onUpdateSettings { it.copy(paperSize = v, activePreset = SettingsPreset.CUSTOM) }
        dialogPicker = null
        if (v == PaperSize.CUSTOM) showCustomSizeDialog = true
      },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.ORIENTATION -> RadioOptionDialog(
      title = "Orientation",
      options = PageOrientation.entries.map { Triple(it, it.label, null) },
      selected = settings.orientation,
      onSelect = { v -> onUpdateSettings { it.copy(orientation = v, activePreset = SettingsPreset.CUSTOM) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.QUALITY -> RadioOptionDialog(
      title = "Quality preset",
      options = QualityPreset.entries.map { Triple(it, "${it.label} (${it.dpi} DPI)", null) },
      selected = settings.qualityPreset,
      onSelect = { v -> onUpdateSettings { it.copy(qualityPreset = v, activePreset = SettingsPreset.CUSTOM) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.COLOR_MODE -> RadioOptionDialog(
      title = "Color mode",
      options = ColorMode.entries.map { Triple(it, it.label, null) },
      selected = settings.colorMode,
      onSelect = { v -> onUpdateSettings { it.copy(colorMode = v, activePreset = SettingsPreset.CUSTOM) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.SCALING -> RadioOptionDialog(
      title = "Scaling mode",
      options = ScalingMode.entries.map { Triple(it, it.label, null) },
      selected = settings.scalingMode,
      onSelect = { v -> onUpdateSettings { it.copy(scalingMode = v, activePreset = SettingsPreset.CUSTOM) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.MARGINS -> RadioOptionDialog(
      title = "Margins",
      options = MarginMode.entries.map { Triple(it, it.label, null) },
      selected = settings.marginMode,
      onSelect = { v -> onUpdateSettings { it.copy(marginMode = v, activePreset = SettingsPreset.CUSTOM) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.DESTINATION -> RadioOptionDialog(
      title = "Storage destination",
      options = StorageDestination.entries.map { Triple(it, it.label, it.relativePath) },
      selected = settings.storageDestination,
      onSelect = { v ->
        dialogPicker = null
        if (v == StorageDestination.CUSTOM_DIRECTORY && settings.customDirectoryUri.isBlank()) {
          onPickCustomFolder()
        } else {
          onUpdateSettings { it.copy(storageDestination = v) }
        }
      },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.FILENAME_TEMPLATE -> RadioOptionDialog(
      title = "Filename template",
      options = FilenameTemplate.entries.map { Triple(it, it.label, it.pattern) },
      selected = settings.filenameTemplate,
      onSelect = { v -> onUpdateSettings { it.copy(filenameTemplate = v) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.DATE_FORMAT -> RadioOptionDialog(
      title = "Date format",
      options = DateFormatOption.entries.map { Triple(it, it.label, it.pattern) },
      selected = settings.dateFormat,
      onSelect = { v -> onUpdateSettings { it.copy(dateFormat = v) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.DUPLICATE_POLICY -> RadioOptionDialog(
      title = "Duplicate handling",
      options = DuplicatePolicy.entries.map { Triple(it, it.label, it.description) },
      selected = settings.duplicatePolicy,
      onSelect = { v -> onUpdateSettings { it.copy(duplicatePolicy = v) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    SettingsDialog.THEME -> RadioOptionDialog(
      title = "Theme",
      options = ThemeMode.entries.map { Triple(it, it.label, null) },
      selected = settings.themeMode,
      onSelect = { v -> onUpdateSettings { it.copy(themeMode = v) }; dialogPicker = null },
      onDismiss = { dialogPicker = null }
    )
    null -> Unit
  }

  if (confirmClearHistory) {
    AlertDialog(
      onDismissRequest = { confirmClearHistory = false },
      title = { Text("Clear download history?") },
      text = { Text("This clears QuickPDF's local history log. Your saved PDF files in Downloads will NOT be deleted.") },
      confirmButton = {
        TextButton(onClick = { confirmClearHistory = false; onClearHistory() }) {
          Text("Clear history")
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") }
      }
    )
  }

  if (showCustomSizeDialog) {
    var widthStr by remember { mutableStateOf(settings.customWidth.toString()) }
    var heightStr by remember { mutableStateOf(settings.customHeight.toString()) }
    var unit by remember { mutableStateOf(settings.customDimensionUnit) }

    AlertDialog(
      onDismissRequest = { showCustomSizeDialog = false },
      title = { Text("Custom page dimensions") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = widthStr,
            onValueChange = { widthStr = it },
            label = { Text("Width (${unit.label})") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true
          )
          OutlinedTextField(
            value = heightStr,
            onValueChange = { heightStr = it },
            label = { Text("Height (${unit.label})") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DimensionUnit.entries.forEach { u ->
              TextButton(onClick = { unit = u }) {
                Text(if (unit == u) "[${u.label}]" else u.label)
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val w = widthStr.toFloatOrNull()?.coerceIn(20f, 3000f) ?: 210f
          val h = heightStr.toFloatOrNull()?.coerceIn(20f, 3000f) ?: 297f
          onUpdateSettings {
            it.copy(
              paperSize = PaperSize.CUSTOM,
              customWidth = w,
              customHeight = h,
              customDimensionUnit = unit,
              activePreset = SettingsPreset.CUSTOM
            )
          }
          showCustomSizeDialog = false
        }) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showCustomSizeDialog = false }) { Text("Cancel") }
      }
    )
  }
}

private enum class SettingsDialog {
  OPERATION_MODE, PRESET, PAPER_SIZE, ORIENTATION, QUALITY, COLOR_MODE,
  SCALING, MARGINS, DESTINATION, FILENAME_TEMPLATE, DATE_FORMAT, DUPLICATE_POLICY, THEME
}

@Composable
private fun SettingsSectionCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(horizontal = 4.dp)
    )
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        content()
      }
    }
  }
}

@Composable
private fun SettingsValueRow(
  title: String,
  value: String,
  subtitle: String? = null,
  onClick: () -> Unit,
  testTag: String? = null,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
      .clickable { onClick() }
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
    Text(
      text = value,
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.primary
    )
  }
}

@Composable
private fun SettingsSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String? = null,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) }
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
    )
  }
}

@Composable
private fun AskCheckboxRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) },
    verticalAlignment = Alignment.CenterVertically
  ) {
    Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    Text(label, style = MaterialTheme.typography.bodyMedium)
  }
}

@Composable
private fun <T> RadioOptionDialog(
  title: String,
  options: List<Triple<T, String, String?>>,
  selected: T,
  onSelect: (T) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      LazyColumn {
        items(options.size) { index ->
          val (value, label, desc) = options[index]
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onSelect(value) }
              .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            RadioButton(selected = value == selected, onClick = { onSelect(value) })
            Column(modifier = Modifier.padding(start = 8.dp)) {
              Text(label, style = MaterialTheme.typography.bodyLarge)
              if (!desc.isNullOrBlank()) {
                Text(
                  text = desc,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    }
  )
}
