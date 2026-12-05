package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import com.example.ui.components.QuickPdfIcons
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Combines user-selected images or screenshots into one aspect-ratio-preserving multi-page PDF.
 * Uses Android's zero-permission Photo Picker (PickMultipleVisualMedia).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagesToPdfScreen(
  selectedImages: List<Uri>,
  onAddImages: (List<Uri>) -> Unit,
  onMoveImage: (fromIndex: Int, toIndex: Int) -> Unit,
  onRemoveImage: (Int) -> Unit,
  onClearAll: () -> Unit,
  onConvert: (customName: String?) -> Unit,
  onClose: () -> Unit,
) {
  BackHandler { onClose() }

  val context = LocalContext.current
  var filename by remember { mutableStateOf("") }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
  ) { uris ->
    if (uris.isNotEmpty()) {
      onAddImages(uris)
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Images to PDF") },
        navigationIcon = {
          IconButton(onClick = onClose, modifier = Modifier.testTag("images_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        }
      )
    },
    bottomBar = {
      Surface(tonalElevation = 3.dp) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          OutlinedTextField(
            value = filename,
            onValueChange = { filename = it },
            label = { Text("Optional filename") },
            suffix = { Text(".pdf") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("images_filename_input")
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            FilledTonalButton(
              onClick = {
                photoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              },
              modifier = Modifier
                .weight(1f)
                .testTag("images_pick_button")
            ) {
              Icon(QuickPdfIcons.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Select Images")
            }
            Button(
              onClick = { onConvert(filename) },
              enabled = selectedImages.isNotEmpty(),
              modifier = Modifier
                .weight(1f)
                .testTag("images_create_pdf_button")
            ) {
              Icon(QuickPdfIcons.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Create PDF (${selectedImages.size})")
            }
          }
        }
      }
    }
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter
    ) {
      if (selectedImages.isEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 560.dp)
            .padding(32.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center
        ) {
          Icon(
            imageVector = QuickPdfIcons.Image,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary
          )
          Spacer(Modifier.height(12.dp))
          Text(
            text = "Combine images or screenshots into PDF",
            style = MaterialTheme.typography.titleLarge
          )
          Spacer(Modifier.height(6.dp))
          Text(
            text = "Select one or more photos or screenshots using Android Photo Picker. You can reorder pages before creating an image-based PDF. EXIF rotation and aspect ratio are preserved automatically.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Spacer(Modifier.height(18.dp))
          OutlinedButton(
            onClick = {
              photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            }
          ) {
            Text("Choose Images")
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "${selectedImages.size} image page(s) • Output is image-based PDF",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              OutlinedButton(onClick = onClearAll) {
                Text("Clear all")
              }
            }
          }

          itemsIndexed(selectedImages, key = { idx, uri -> "${idx}_$uri" }) { index, uri ->
            val label = remember(uri) {
              runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                  if (c.moveToFirst()) c.getString(0) else null
                }
              }.getOrNull() ?: uri.lastPathSegment ?: "Image ${index + 1}"
            }

            Card(
              modifier = Modifier.fillMaxWidth(),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Text(
                  text = "${index + 1}.",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Text(
                    text = "Page ${index + 1} of ${selectedImages.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                IconButton(
                  onClick = { onMoveImage(index, index - 1) },
                  enabled = index > 0
                ) {
                  Icon(QuickPdfIcons.ArrowUpward, contentDescription = "Move page up")
                }
                IconButton(
                  onClick = { onMoveImage(index, index + 1) },
                  enabled = index < selectedImages.lastIndex
                ) {
                  Icon(QuickPdfIcons.ArrowDownward, contentDescription = "Move page down")
                }
                IconButton(onClick = { onRemoveImage(index) }) {
                  Icon(Icons.Filled.Delete, contentDescription = "Remove image")
                }
              }
            }
          }
        }
      }
    }
  }
}
