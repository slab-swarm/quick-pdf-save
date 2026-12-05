package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AlwaysAskConfig
import com.example.model.ConversionOverrides
import com.example.model.MarginMode
import com.example.model.PageOrientation
import com.example.model.PaperSize
import com.example.model.QualityPreset
import com.example.model.QuickPdfSettings
import com.example.model.ScalingMode
import com.example.model.StorageDestination

/**
 * Compact Material 3 Bottom Sheet used for:
 * - Mode 2 (Quick Settings)
 * - Mode 3 (Always Ask — showing ONLY fields the user opted into!)
 * - Home "Change Quick Settings" quick editor
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSettingsBottomSheet(
  title: String,
  settings: QuickPdfSettings,
  initialFilename: String?,
  isAlwaysAskMode: Boolean,
  isDefaultSettingsEditor: Boolean,
  onDismiss: () -> Unit,
  onConfirmSave: (ConversionOverrides) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val ask: AlwaysAskConfig = settings.alwaysAskConfig

  var filename by remember(initialFilename) { mutableStateOf(initialFilename.orEmpty()) }
  var paperSize by remember(settings.paperSize) { mutableStateOf(settings.paperSize) }
  var orientation by remember(settings.orientation) { mutableStateOf(settings.orientation) }
  var quality by remember(settings.qualityPreset) { mutableStateOf(settings.qualityPreset) }
  var destination by remember(settings.storageDestination) { mutableStateOf(settings.storageDestination) }
  var marginMode by remember(settings.marginMode) { mutableStateOf(settings.marginMode) }
  var scalingMode by remember(settings.scalingMode) { mutableStateOf(settings.scalingMode) }
  var pageRange by remember(settings.pageRangeSpec) { mutableStateOf(settings.pageRangeSpec) }
  var previewBeforeSaving by remember(settings.previewBeforeSaving) { mutableStateOf(settings.previewBeforeSaving) }
  var rememberSettings by remember { mutableStateOf(isDefaultSettingsEditor) }

  val showFilename = !isDefaultSettingsEditor && (!isAlwaysAskMode || ask.askFilename)
  val showPaperSize = !isAlwaysAskMode || ask.askPageSize
  val showOrientation = !isAlwaysAskMode || ask.askOrientation
  val showMargins = isAlwaysAskMode && ask.askMargins
  val showScaling = isAlwaysAskMode && ask.askScaling
  val showPageRange = isAlwaysAskMode && ask.askPageRange
  val showQuality = !isAlwaysAskMode || ask.askQuality
  val showDestination = !isAlwaysAskMode || ask.askDestination
  val showPreviewToggle = !isDefaultSettingsEditor && (!isAlwaysAskMode || ask.showPreview)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .navigationBarsPadding()
        .padding(bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (showFilename) {
        OutlinedTextField(
          value = filename,
          onValueChange = { filename = it },
          label = { Text("Filename") },
          suffix = { Text(".pdf") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_sheet_filename_input")
        )
      }

      if (showPaperSize) {
        EnumDropdownField(
          label = "Paper size",
          selectedLabel = paperSize.label,
          options = PaperSize.entries.map { it to it.label },
          onSelect = { paperSize = it },
          testTag = "quick_sheet_paper_size"
        )
      }

      if (showOrientation) {
        EnumDropdownField(
          label = "Orientation",
          selectedLabel = orientation.label,
          options = PageOrientation.entries.map { it to it.label },
          onSelect = { orientation = it },
          testTag = "quick_sheet_orientation"
        )
      }

      if (showMargins) {
        EnumDropdownField(
          label = "Margins",
          selectedLabel = marginMode.label,
          options = MarginMode.entries.map { it to it.label },
          onSelect = { marginMode = it },
          testTag = "quick_sheet_margins"
        )
      }

      if (showScaling) {
        EnumDropdownField(
          label = "Scaling",
          selectedLabel = scalingMode.label,
          options = ScalingMode.entries.map { it to it.label },
          onSelect = { scalingMode = it },
          testTag = "quick_sheet_scaling"
        )
      }

      if (showPageRange) {
        OutlinedTextField(
          value = pageRange,
          onValueChange = { pageRange = it },
          label = { Text("Page range (e.g., 1-3, 5 or blank for all)") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_sheet_page_range")
        )
      }

      if (showQuality) {
        EnumDropdownField(
          label = "Quality",
          selectedLabel = quality.label,
          options = QualityPreset.entries.map { it to it.label },
          onSelect = { quality = it },
          testTag = "quick_sheet_quality"
        )
      }

      if (showDestination) {
        EnumDropdownField(
          label = "Destination",
          selectedLabel = if (destination == StorageDestination.CUSTOM_DIRECTORY && settings.customDirectoryLabel.isNotBlank()) {
            settings.customDirectoryLabel
          } else {
            destination.label
          },
          options = listOf(
            StorageDestination.DOWNLOADS to StorageDestination.DOWNLOADS.label,
            StorageDestination.DOWNLOADS_QUICKPDF to StorageDestination.DOWNLOADS_QUICKPDF.label,
          ) + if (settings.customDirectoryUri.isNotBlank()) {
            listOf(StorageDestination.CUSTOM_DIRECTORY to settings.customDirectoryLabel.ifBlank { "Custom folder" })
          } else emptyList(),
          onSelect = { destination = it },
          testTag = "quick_sheet_destination"
        )
      }

      if (showPreviewToggle) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth()
        ) {
          Checkbox(
            checked = previewBeforeSaving,
            onCheckedChange = { previewBeforeSaving = it },
            modifier = Modifier.testTag("quick_sheet_preview_checkbox")
          )
          Text(
            text = "Preview before closing",
            style = MaterialTheme.typography.bodyLarge
          )
        }
      }

      if (!isDefaultSettingsEditor) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth()
        ) {
          Checkbox(
            checked = rememberSettings,
            onCheckedChange = { rememberSettings = it },
            modifier = Modifier.testTag("quick_sheet_remember_checkbox")
          )
          Text(
            text = "Remember these settings",
            style = MaterialTheme.typography.bodyLarge
          )
        }
      }

      Spacer(modifier = Modifier.height(4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier
            .weight(1f)
            .testTag("quick_sheet_cancel_button")
        ) {
          Text("Cancel")
        }
        Button(
          onClick = {
            onConfirmSave(
              ConversionOverrides(
                customFilename = filename.trim().takeIf { it.isNotBlank() && showFilename },
                paperSize = paperSize,
                orientation = orientation,
                marginMode = marginMode,
                scalingMode = scalingMode,
                pageRangeSpec = pageRange.trim(),
                qualityPreset = quality,
                storageDestination = destination,
                previewBeforeSaving = previewBeforeSaving,
                rememberSettings = rememberSettings,
              )
            )
          },
          modifier = Modifier
            .weight(1f)
            .testTag("quick_sheet_save_button")
        ) {
          Text(if (isDefaultSettingsEditor) "Apply Defaults" else "Save PDF")
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> EnumDropdownField(
  label: String,
  selectedLabel: String,
  options: List<Pair<T, String>>,
  onSelect: (T) -> Unit,
  testTag: String,
) {
  var expanded by remember { mutableStateOf(false) }

  ExposedDropdownMenuBox(
    expanded = expanded,
    onExpandedChange = { expanded = !expanded },
    modifier = Modifier.fillMaxWidth()
  ) {
    OutlinedTextField(
      value = selectedLabel,
      onValueChange = {},
      readOnly = true,
      label = { Text(label) },
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
      modifier = Modifier
        .fillMaxWidth()
        .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
        .testTag(testTag)
    )
    ExposedDropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false }
    ) {
      options.forEach { (value, optionLabel) ->
        DropdownMenuItem(
          text = { Text(optionLabel) },
          onClick = {
            onSelect(value)
            expanded = false
          }
        )
      }
    }
  }
}
