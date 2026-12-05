package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import com.example.ui.components.QuickPdfIcons
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DownloadHistoryEntity
import com.example.model.QuickPdfSettings
import com.example.model.SettingsPreset
import com.example.model.StorageDestination
import com.example.notification.QuickPdfNotificationManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  settings: QuickPdfSettings,
  recentDownloads: List<DownloadHistoryEntity>,
  onOpenHelp: () -> Unit,
  onOpenQuickSettings: () -> Unit,
  onApplyPreset: (SettingsPreset) -> Unit,
  onOpenDocumentBrowser: () -> Unit,
  onPickExistingFile: () -> Unit,
  onOpenPasteLink: () -> Unit,
  onOpenImagesToPdf: () -> Unit,
  onOpenVirtualPrinterSetup: () -> Unit,
  onViewAllHistory: () -> Unit,
  onOpenPdf: (DownloadHistoryEntity) -> Unit,
  onPreviewPdf: (DownloadHistoryEntity) -> Unit,
  onSharePdf: (DownloadHistoryEntity) -> Unit,
  onRenamePdf: (DownloadHistoryEntity) -> Unit,
  onDetailsPdf: (DownloadHistoryEntity) -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = {
        Column {
          Text(
            text = "QuickPDF",
            style = MaterialTheme.typography.headlineSmall
          )
          Text(
            text = "Ready to save documents locally",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      actions = {
        IconButton(
          onClick = onOpenHelp,
          modifier = Modifier.testTag("home_help_button")
        ) {
          Icon(
            imageVector = QuickPdfIcons.HelpOutline,
            contentDescription = "Help and workflow guide"
          )
        }
      },
      colors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.surface
      )
    )

    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.TopCenter
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        // Default Conversion Summary Card
        item {
          ElevatedCard(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("home_default_conversion_card"),
            colors = CardDefaults.elevatedCardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainer
            )
          ) {
            Column(
              modifier = Modifier.padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = "DEFAULT CONVERSION",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary
                )
                Surface(
                  color = if (settings.officialDocumentProtection) {
                    MaterialTheme.colorScheme.tertiaryContainer
                  } else {
                    MaterialTheme.colorScheme.surfaceVariant
                  },
                  shape = MaterialTheme.shapes.small
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                  ) {
                    Icon(
                      imageVector = QuickPdfIcons.VerifiedUser,
                      contentDescription = "Official Document Protection status",
                      modifier = Modifier.size(14.dp),
                      tint = if (settings.officialDocumentProtection) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                      } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                      }
                    )
                    Text(
                      text = if (settings.officialDocumentProtection) "Protection ON" else "Protection OFF",
                      style = MaterialTheme.typography.labelSmall,
                      color = if (settings.officialDocumentProtection) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                      } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                      }
                    )
                  }
                }
              }

              SummaryRow("Mode", settings.operationMode.label)
              SummaryRow("Paper size", settings.paperSize.label)
              SummaryRow("Orientation", settings.orientation.label)
              SummaryRow("Quality", settings.qualityPreset.label)
              SummaryRow(
                "Destination",
                if (settings.storageDestination == StorageDestination.CUSTOM_DIRECTORY && settings.customDirectoryLabel.isNotBlank()) {
                  settings.customDirectoryLabel
                } else {
                  settings.storageDestination.label
                }
              )

              Spacer(modifier = Modifier.height(2.dp))

              FilledTonalButton(
                onClick = onOpenQuickSettings,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("home_change_quick_settings_button")
              ) {
                Icon(QuickPdfIcons.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Change Quick Settings")
              }
            }
          }
        }

        // Quick Presets Row
        item {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "PRESETS",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              listOf(
                SettingsPreset.GOVERNMENT_APPLICATION,
                SettingsPreset.OFFICIAL_CERTIFICATE,
                SettingsPreset.WEBPAGE,
                SettingsPreset.LANDSCAPE_DOCUMENT,
                SettingsPreset.SMALL_PDF,
              ).forEach { preset ->
                FilterChip(
                  selected = settings.activePreset == preset,
                  onClick = { onApplyPreset(preset) },
                  label = { Text(preset.label) },
                  modifier = Modifier.testTag("preset_chip_${preset.name.lowercase()}")
                )
              }
            }
          }
        }

        // Quick Tools Grid (2x2 clean tactile cards + Virtual Printer shortcut)
        item {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "DOCUMENT TOOLS",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              HomeToolCard(
                title = "Document Browser",
                subtitle = "For login & blob forms",
                icon = QuickPdfIcons.Language,
                onClick = onOpenDocumentBrowser,
                modifier = Modifier
                  .weight(1f)
                  .testTag("home_open_browser_button")
              )
              HomeToolCard(
                title = "Convert File",
                subtitle = "PDF, HTML, or text",
                icon = QuickPdfIcons.FolderOpen,
                onClick = onPickExistingFile,
                modifier = Modifier
                  .weight(1f)
                  .testTag("home_convert_file_button")
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              HomeToolCard(
                title = "Paste Link",
                subtitle = "Direct HTTPS PDF URL",
                icon = QuickPdfIcons.Link,
                onClick = onOpenPasteLink,
                modifier = Modifier
                  .weight(1f)
                  .testTag("home_paste_link_button")
              )
              HomeToolCard(
                title = "Images to PDF",
                subtitle = "Combine & reorder",
                icon = QuickPdfIcons.Collections,
                onClick = onOpenImagesToPdf,
                modifier = Modifier
                  .weight(1f)
                  .testTag("home_images_to_pdf_button")
              )
            }

            // Virtual PDF Printer Setup Tip Banner
            OutlinedCard(
              onClick = onOpenVirtualPrinterSetup,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("home_virtual_printer_card")
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                Box(
                  modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = QuickPdfIcons.Print,
                    contentDescription = "Virtual PDF Printer",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Chrome Print Fallback: Virtual PDF Printer",
                    style = MaterialTheme.typography.titleSmall
                  )
                  Text(
                    text = "Enable 'QuickPDF – Save to Downloads' in Android Print settings for authenticated portals.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
              }
            }
          }
        }

        // Recent Downloads Section (strictly real saved records; never fake samples!)
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "RECENT DOWNLOADS",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (recentDownloads.isNotEmpty()) {
              TextButton(onClick = onViewAllHistory) {
                Text("View all")
              }
            }
          }
        }

        if (recentDownloads.isEmpty()) {
          item {
            Card(
              modifier = Modifier
                .fillMaxWidth()
                .testTag("home_empty_recent_card"),
              colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
              )
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Icon(
                  imageVector = QuickPdfIcons.Description,
                  contentDescription = null,
                  modifier = Modifier.size(36.dp),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                  text = "No documents saved yet",
                  style = MaterialTheme.typography.titleMedium
                )
                Text(
                  text = "Share any PDF or document from Chrome, Android Files, or a PDF viewer to QuickPDF to save it directly to Downloads.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          }
        } else {
          items(recentDownloads, key = { it.id }) { item ->
            RecentDownloadRow(
              item = item,
              onOpen = { onOpenPdf(item) },
              onPreview = { onPreviewPdf(item) },
              onShare = { onSharePdf(item) },
              onRename = { onRenamePdf(item) },
              onDetails = { onDetailsPdf(item) },
            )
          }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
      }
    }
  }
}

@Composable
private fun SummaryRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurface
    )
  }
}

@Composable
private fun HomeToolCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    onClick = onClick,
    modifier = modifier,
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainer
    )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Icon(
        imageVector = icon,
        contentDescription = title,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(24.dp)
      )
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

@Composable
private fun RecentDownloadRow(
  item: DownloadHistoryEntity,
  onOpen: () -> Unit,
  onPreview: () -> Unit,
  onShare: () -> Unit,
  onRename: () -> Unit,
  onDetails: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(enabled = item.fileAvailable) { onOpen() },
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainer
    )
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Icon(
        imageVector = QuickPdfIcons.PictureAsPdf,
        contentDescription = "PDF document",
        tint = if (item.fileAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        modifier = Modifier.size(28.dp)
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = item.displayName,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        val pageLabel = if (item.pageCount == 1) "1 page" else "${item.pageCount} pages"
        Text(
          text = if (item.fileAvailable) {
            "$pageLabel • ${QuickPdfNotificationManager.formatBytes(item.fileSizeBytes)} • ${item.destinationLabel}"
          } else {
            "File moved or deleted externally"
          },
          style = MaterialTheme.typography.bodySmall,
          color = if (item.fileAvailable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
        )
        if (item.preservedOriginalBytes && item.fileAvailable) {
          AssistChip(
            onClick = onDetails,
            label = { Text("Original bytes preserved", style = MaterialTheme.typography.labelSmall) }
          )
        }
      }
      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Filled.MoreVert, contentDescription = "More actions for ${item.displayName}")
        }
        DropdownMenu(
          expanded = menuExpanded,
          onDismissRequest = { menuExpanded = false }
        ) {
          if (item.fileAvailable) {
            DropdownMenuItem(text = { Text("Open") }, onClick = { menuExpanded = false; onOpen() })
            DropdownMenuItem(text = { Text("Preview & Inspect") }, onClick = { menuExpanded = false; onPreview() })
            DropdownMenuItem(text = { Text("Share") }, onClick = { menuExpanded = false; onShare() })
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menuExpanded = false; onRename() })
            HorizontalDivider()
          }
          DropdownMenuItem(text = { Text("Details") }, onClick = { menuExpanded = false; onDetails() })
        }
      }
    }
  }
}
