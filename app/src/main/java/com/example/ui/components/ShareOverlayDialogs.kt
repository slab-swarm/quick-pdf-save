package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ActiveJobUiState
import com.example.model.OperationState
import com.example.notification.QuickPdfNotificationManager

/**
 * Minimal processing & honest acquisition failure surface shown during Instant Save
 * or active document acquisition without opening the full dashboard unnecessarily.
 */
@Composable
fun ShareProcessingOverlay(
  jobState: ActiveJobUiState,
  onCancel: () -> Unit,
  onOpenVirtualPrinterSetup: () -> Unit,
  onOpenDocumentBrowser: (String?) -> Unit,
  onRetry: () -> Unit,
  onConvertTextToPdf: () -> Unit,
  onOpenSavedPdf: (String) -> Unit,
  onDismissAndReturn: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(20.dp),
      contentAlignment = Alignment.Center
    ) {
      ElevatedCard(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 460.dp),
        colors = CardDefaults.elevatedCardColors(
          containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = MaterialTheme.shapes.large,
      ) {
        when (jobState.state) {
          OperationState.RECEIVED,
          OperationState.VALIDATING,
          OperationState.ACQUIRING,
          OperationState.PROCESSING,
          OperationState.SAVING,
          OperationState.VERIFYING -> {
            Column(
              modifier = Modifier.padding(24.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Text(
                text = "QuickPDF",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
              )
              Text(
                text = "Saving document…",
                style = MaterialTheme.typography.headlineSmall
              )
              Text(
                text = jobState.statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              if (jobState.progressIndeterminate) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              } else {
                LinearProgressIndicator(
                  progress = { jobState.progressFraction.coerceIn(0f, 1f) },
                  modifier = Modifier.fillMaxWidth()
                )
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
              ) {
                OutlinedButton(
                  onClick = onCancel,
                  modifier = Modifier.testTag("processing_cancel_button")
                ) {
                  Text("Cancel")
                }
              }
            }
          }

          OperationState.COMPLETED -> {
            val res = jobState.result
            Column(
              modifier = Modifier.padding(24.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Icon(
                  imageVector = Icons.Filled.CheckCircle,
                  contentDescription = "Saved",
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(28.dp)
                )
                Text(
                  text = if (res?.skippedAsIdentical == true) "Duplicate skipped" else "PDF saved successfully",
                  style = MaterialTheme.typography.titleLarge
                )
              }
              if (res != null) {
                Text(
                  text = res.displayName,
                  style = MaterialTheme.typography.titleMedium
                )
                Text(
                  text = "${res.destinationLabel} • ${res.pageCount} page(s) • ${QuickPdfNotificationManager.formatBytes(res.fileSizeBytes)}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!res.protectionNote.isNullOrBlank()) {
                  Text(
                    text = res.protectionNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                  )
                }
                if (!res.warningMessage.isNullOrBlank()) {
                  Text(
                    text = res.warningMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                  )
                }
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                OutlinedButton(
                  onClick = onDismissAndReturn,
                  modifier = Modifier
                    .weight(1f)
                    .testTag("completed_done_button")
                ) {
                  Text("Done")
                }
                if (res != null) {
                  Button(
                    onClick = { onOpenSavedPdf(res.contentUri) },
                    modifier = Modifier
                      .weight(1f)
                      .testTag("completed_open_button")
                  ) {
                    Text("Open PDF")
                  }
                }
              }
            }
          }

          OperationState.FAILED -> {
            val failure = jobState.failure
            Column(
              modifier = Modifier.padding(24.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Icon(
                  imageVector = QuickPdfIcons.ErrorOutline,
                  contentDescription = "Document unavailable",
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(28.dp)
                )
                Text(
                  text = failure?.title ?: "Document unavailable",
                  style = MaterialTheme.typography.titleLarge
                )
              }

              Text(
                text = failure?.explanation
                  ?: "QuickPDF could not obtain a valid PDF from the shared item.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )

              Spacer(modifier = Modifier.height(4.dp))

              if (failure?.canOfferVirtualPrinter == true) {
                Button(
                  onClick = onOpenVirtualPrinterSetup,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("failure_virtual_printer_button")
                ) {
                  Icon(QuickPdfIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.size(8.dp))
                  Text("Use Virtual PDF Printer")
                }
              }

              if (failure?.canOfferDocumentBrowser == true) {
                FilledTonalButton(
                  onClick = { onOpenDocumentBrowser(failure.sourceUrlForBrowser) },
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("failure_open_browser_button")
                ) {
                  Icon(QuickPdfIcons.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.size(8.dp))
                  Text("Open in QuickPDF Browser")
                }
              }

              if (failure?.canOfferTextToPdf == true) {
                FilledTonalButton(
                  onClick = onConvertTextToPdf,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("failure_convert_text_button")
                ) {
                  Icon(QuickPdfIcons.TextSnippet, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.size(8.dp))
                  Text("Convert Text to PDF")
                }
              }

              if (failure?.canOfferRetry == true) {
                OutlinedButton(
                  onClick = onRetry,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("failure_retry_button")
                ) {
                  Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.size(8.dp))
                  Text("Retry")
                }
              }

              TextButton(
                onClick = onDismissAndReturn,
                modifier = Modifier
                  .align(Alignment.End)
                  .testTag("failure_return_button")
              ) {
                Text(if (jobState.isFromShareIntent) "Return to previous app" else "Close")
              }
            }
          }

          OperationState.CANCELLED -> {
            Column(
              modifier = Modifier.padding(24.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Text("Operation cancelled", style = MaterialTheme.typography.titleLarge)
              Text(
                "No partial PDF was published to Downloads.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              TextButton(
                onClick = onDismissAndReturn,
                modifier = Modifier.align(Alignment.End)
              ) {
                Text("Close")
              }
            }
          }
        }
      }
    }
  }
}
