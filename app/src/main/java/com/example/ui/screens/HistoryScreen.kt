package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import com.example.ui.components.QuickPdfIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DownloadHistoryEntity
import com.example.notification.QuickPdfNotificationManager
import com.example.ui.viewmodel.HistoryFilter
import com.example.ui.viewmodel.HistorySortOrder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
  items: List<DownloadHistoryEntity>,
  totalAvailableCountAndBytes: Pair<Int, Long>,
  searchQuery: String,
  sortOrder: HistorySortOrder,
  filter: HistoryFilter,
  onSearchQueryChange: (String) -> Unit,
  onSortOrderChange: (HistorySortOrder) -> Unit,
  onFilterChange: (HistoryFilter) -> Unit,
  onRefreshAvailability: () -> Unit,
  onOpenPdf: (DownloadHistoryEntity) -> Unit,
  onPreviewPdf: (DownloadHistoryEntity) -> Unit,
  onSharePdf: (DownloadHistoryEntity) -> Unit,
  onRenamePdf: (DownloadHistoryEntity) -> Unit,
  onDetailsPdf: (DownloadHistoryEntity) -> Unit,
  onRemoveFromHistory: (DownloadHistoryEntity) -> Unit,
  onDeleteFileAndHistory: (DownloadHistoryEntity) -> Unit,
) {
  var showSearch by remember { mutableStateOf(false) }
  var showSortMenu by remember { mutableStateOf(false) }
  var deleteConfirmTarget by remember { mutableStateOf<DownloadHistoryEntity?>(null) }

  val grouped = remember(items, sortOrder) {
    if (sortOrder == HistorySortOrder.NEWEST || sortOrder == HistorySortOrder.OLDEST) {
      groupByDateBucket(items)
    } else {
      listOf("All Documents" to items)
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = {
        Column {
          Text("Download History", style = MaterialTheme.typography.headlineSmall)
          val (count, totalBytes) = totalAvailableCountAndBytes
          Text(
            text = if (count == 0) {
              "Local device history only"
            } else {
              "$count available PDF(s) • ${QuickPdfNotificationManager.formatBytes(totalBytes)} total"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      },
      actions = {
        IconButton(
          onClick = {
            showSearch = !showSearch
            if (!showSearch) onSearchQueryChange("")
          },
          modifier = Modifier.testTag("history_search_toggle")
        ) {
          Icon(
            imageVector = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
            contentDescription = "Search download history"
          )
        }
        Box {
          IconButton(
            onClick = { showSortMenu = true },
            modifier = Modifier.testTag("history_sort_button")
          ) {
            Icon(QuickPdfIcons.Sort, contentDescription = "Sort download history")
          }
          DropdownMenu(
            expanded = showSortMenu,
            onDismissRequest = { showSortMenu = false }
          ) {
            HistorySortOrder.entries.forEach { option ->
              DropdownMenuItem(
                text = {
                  Text(
                    text = if (option == sortOrder) "✓ ${option.label}" else option.label
                  )
                },
                onClick = {
                  onSortOrderChange(option)
                  showSortMenu = false
                }
              )
            }
          }
        }
        IconButton(
          onClick = onRefreshAvailability,
          modifier = Modifier.testTag("history_refresh_button")
        ) {
          Icon(Icons.Filled.Refresh, contentDescription = "Check file availability")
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
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp)
      ) {
        if (showSearch) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Search filename, folder, or method…") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchQueryChange("") }) {
                  Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
              .testTag("history_search_input")
          )
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          HistoryFilter.entries.forEach { f ->
            FilterChip(
              selected = filter == f,
              onClick = { onFilterChange(f) },
              label = { Text(f.label) },
              modifier = Modifier.testTag("history_filter_${f.name.lowercase()}")
            )
          }
        }

        if (items.isEmpty()) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(32.dp),
            contentAlignment = Alignment.Center
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Icon(
                imageVector = QuickPdfIcons.History,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Text(
                text = if (searchQuery.isNotBlank() || filter != HistoryFilter.ALL) {
                  "No matching documents"
                } else {
                  "No download history yet"
                },
                style = MaterialTheme.typography.titleMedium
              )
              Text(
                text = "Saved PDFs appear here automatically with page count, size, and live file availability.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            grouped.forEach { (bucketTitle, bucketItems) ->
              if (bucketItems.isNotEmpty()) {
                item(key = "header_$bucketTitle") {
                  Text(
                    text = bucketTitle.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                  )
                }
                items(bucketItems, key = { it.id }) { entity ->
                  HistoryItemCard(
                    item = entity,
                    onOpen = { onOpenPdf(entity) },
                    onPreview = { onPreviewPdf(entity) },
                    onShare = { onSharePdf(entity) },
                    onRename = { onRenamePdf(entity) },
                    onDetails = { onDetailsPdf(entity) },
                    onRemoveFromHistory = { onRemoveFromHistory(entity) },
                    onRequestDeleteFile = { deleteConfirmTarget = entity }
                  )
                }
              }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
          }
        }
      }
    }
  }

  deleteConfirmTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { deleteConfirmTarget = null },
      title = { Text("Delete PDF file?") },
      text = {
        Text("This permanently deletes '${target.displayName}' from device storage and removes it from QuickPDF history.")
      },
      confirmButton = {
        TextButton(
          onClick = {
            deleteConfirmTarget = null
            onDeleteFileAndHistory(target)
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) {
          Text("Delete file")
        }
      },
      dismissButton = {
        TextButton(onClick = { deleteConfirmTarget = null }) {
          Text("Cancel")
        }
      }
    )
  }
}

@Composable
private fun HistoryItemCard(
  item: DownloadHistoryEntity,
  onOpen: () -> Unit,
  onPreview: () -> Unit,
  onShare: () -> Unit,
  onRename: () -> Unit,
  onDetails: () -> Unit,
  onRemoveFromHistory: () -> Unit,
  onRequestDeleteFile: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val timeStr = remember(item.createdAtMillis) {
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.createdAtMillis))
  }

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
        contentDescription = "PDF file",
        tint = if (item.fileAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        modifier = Modifier.size(30.dp)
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
          text = "$pageLabel • ${QuickPdfNotificationManager.formatBytes(item.fileSizeBytes)} • ${item.paperSizeSummary} • $timeStr",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          if (!item.fileAvailable) {
            Text(
              text = "Moved or deleted externally",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error
            )
          } else {
            Text(
              text = item.destinationLabel,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          if (item.preservedOriginalBytes) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
              Icon(
                imageVector = QuickPdfIcons.VerifiedUser,
                contentDescription = "Protected original",
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.tertiary
              )
              Text(
                text = "Protected",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary
              )
            }
          }
        }
      }

      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${item.displayName}")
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
          }
          DropdownMenuItem(text = { Text("View details") }, onClick = { menuExpanded = false; onDetails() })
          HorizontalDivider()
          DropdownMenuItem(
            text = { Text("Remove from history") },
            onClick = { menuExpanded = false; onRemoveFromHistory() }
          )
          if (item.fileAvailable) {
            DropdownMenuItem(
              text = { Text("Delete file…", color = MaterialTheme.colorScheme.error) },
              onClick = { menuExpanded = false; onRequestDeleteFile() }
            )
          }
        }
      }
    }
  }
}

private fun groupByDateBucket(items: List<DownloadHistoryEntity>): List<Pair<String, List<DownloadHistoryEntity>>> {
  val startOfToday = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
  }.timeInMillis
  val startOfYesterday = startOfToday - 24L * 60L * 60L * 1000L

  val today = mutableListOf<DownloadHistoryEntity>()
  val yesterday = mutableListOf<DownloadHistoryEntity>()
  val earlier = mutableListOf<DownloadHistoryEntity>()

  items.forEach { item ->
    when {
      item.createdAtMillis >= startOfToday -> today += item
      item.createdAtMillis >= startOfYesterday -> yesterday += item
      else -> earlier += item
    }
  }
  return buildList {
    if (today.isNotEmpty()) add("Today" to today)
    if (yesterday.isNotEmpty()) add("Yesterday" to yesterday)
    if (earlier.isNotEmpty()) add("Earlier" to earlier)
  }
}
