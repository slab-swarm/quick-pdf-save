package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import com.example.ui.components.QuickPdfIcons
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.PdfAnalysis
import com.example.notification.QuickPdfNotificationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight native PdfRenderer page preview and metadata/protection inspector.
 * Renders one page at a time on a background dispatcher and recycles bitmaps cleanly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPreviewScreen(
  uriString: String,
  title: String,
  onInspectPdf: suspend (String) -> PdfAnalysis?,
  onOpenExternal: (String) -> Unit,
  onShareExternal: (String) -> Unit,
  onClose: () -> Unit,
) {
  BackHandler { onClose() }

  val context = LocalContext.current
  var currentPage by remember { mutableIntStateOf(0) }
  var pageCount by remember { mutableIntStateOf(0) }
  var currentBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var renderError by remember { mutableStateOf<String?>(null) }
  var analysis by remember { mutableStateOf<PdfAnalysis?>(null) }
  var showMetadata by remember { mutableStateOf(false) }

  LaunchedEffect(uriString) {
    analysis = onInspectPdf(uriString)
  }

  LaunchedEffect(uriString, currentPage) {
    renderError = null
    val rendered = withContext(Dispatchers.IO) {
      runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")?.use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            val count = renderer.pageCount
            if (count <= 0) return@runCatching 0 to null
            val safeIdx = currentPage.coerceIn(0, count - 1)
            renderer.openPage(safeIdx).use { page ->
              val targetW = 1080
              val targetH = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetW)
                .toInt()
                .coerceIn(200, 2200)
              val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
              bmp.eraseColor(Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              count to bmp
            }
          }
        }
      }
    }
    rendered.onSuccess { pair ->
      if (pair != null) {
        pageCount = pair.first
        val old = currentBitmap
        currentBitmap = pair.second
        if (old != null && old !== pair.second) old.recycle()
      } else {
        renderError = "Unable to open PDF stream."
      }
    }.onFailure { err ->
      renderError = if (err is SecurityException) {
        "This PDF is password-protected. Open it in a dedicated PDF viewer to enter its password."
      } else {
        err.message ?: "Unable to render preview."
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      currentBitmap?.recycle()
      currentBitmap = null
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        },
        navigationIcon = {
          IconButton(onClick = onClose, modifier = Modifier.testTag("preview_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(
            onClick = { showMetadata = !showMetadata },
            modifier = Modifier.testTag("preview_info_toggle")
          ) {
            Icon(Icons.Filled.Info, contentDescription = "Inspect PDF metadata")
          }
          IconButton(onClick = { onShareExternal(uriString) }) {
            Icon(Icons.Filled.Share, contentDescription = "Share PDF")
          }
          IconButton(onClick = { onOpenExternal(uriString) }) {
            Icon(QuickPdfIcons.OpenInNew, contentDescription = "Open in external PDF viewer")
          }
        }
      )
    },
    bottomBar = {
      if (pageCount > 1) {
        Surface(tonalElevation = 3.dp) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            IconButton(
              onClick = { if (currentPage > 0) currentPage-- },
              enabled = currentPage > 0
            ) {
              Icon(QuickPdfIcons.NavigateBefore, contentDescription = "Previous page")
            }
            Text(
              text = "Page ${currentPage + 1} of $pageCount",
              style = MaterialTheme.typography.titleSmall
            )
            IconButton(
              onClick = { if (currentPage < pageCount - 1) currentPage++ },
              enabled = currentPage < pageCount - 1
            ) {
              Icon(QuickPdfIcons.NavigateNext, contentDescription = "Next page")
            }
          }
        }
      }
    }
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      if (showMetadata && analysis != null) {
        val info = analysis!!
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp)
            .padding(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Text("PDF METADATA & PROTECTION", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text("Pages: ${info.pageCount} • Size: ${QuickPdfNotificationManager.formatBytes(info.fileSizeBytes)}", style = MaterialTheme.typography.bodyMedium)
            info.pageGeometries.firstOrNull()?.let { g ->
              val wMm = (g.widthPt * 25.4f / 72f).toInt()
              val hMm = (g.heightPt * 25.4f / 72f).toInt()
              Text("Page 1 dimensions: $wMm × $hMm mm (${g.widthPt.toInt()} × ${g.heightPt.toInt()} pt)", style = MaterialTheme.typography.bodySmall)
            }
            Text(
              text = "Signature field: ${if (info.hasDigitalSignature) "Detected (preserved)" else "None"} • Encrypted: ${if (info.isEncrypted) "Yes" else "No"}",
              style = MaterialTheme.typography.bodySmall
            )
            Text(
              text = "Interactive form: ${if (info.hasInteractiveForm) "Yes" else "No"} • Annotations/Links: ${if (info.hasAnnotations || info.hasHyperlinks) "Yes" else "No"}",
              style = MaterialTheme.typography.bodySmall
            )
            if (!info.title.isNullOrBlank()) {
              Text("Title metadata: ${info.title}", style = MaterialTheme.typography.bodySmall)
            }
            Text(
              text = "SHA-256: ${info.sha256.take(24)}…",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp)
          .padding(16.dp),
        contentAlignment = Alignment.Center
      ) {
        val bmp = currentBitmap
        when {
          renderError != null -> {
            Text(
              text = renderError!!,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
              modifier = Modifier.padding(24.dp)
            )
          }
          bmp != null -> {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "PDF page ${currentPage + 1}",
              contentScale = ContentScale.FillWidth,
              modifier = Modifier
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Color.White)
            )
          }
          else -> {
            Spacer(Modifier.height(220.dp))
            CircularProgressIndicator()
          }
        }
      }
    }
  }
}
