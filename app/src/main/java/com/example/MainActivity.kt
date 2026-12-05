package com.example

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import com.example.ui.components.QuickPdfIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DownloadHistoryEntity
import com.example.notification.QuickPdfNotificationManager
import com.example.ui.components.QuickSettingsBottomSheet
import com.example.ui.components.ShareProcessingOverlay
import com.example.ui.screens.DocumentBrowserScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImagesToPdfScreen
import com.example.ui.screens.InfoDetailScreen
import com.example.ui.screens.PdfPreviewScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.QuickPdfTheme
import com.example.ui.viewmodel.InfoPageType
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.QuickPdfViewModel
import com.example.ui.viewmodel.SecondaryScreen
import com.example.ui.viewmodel.UiEvent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  private val viewModel: QuickPdfViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    if (savedInstanceState == null) {
      viewModel.handleIncomingIntent(intent)
    }

    setContent {
      QuickPdfRoot(
        viewModel = viewModel,
        onFinishToSourceApp = {
          // Close share task cleanly to return to Chrome or the previous app
          finish()
        },
        onOpenPdfExternal = { uriStr -> openExternalPdf(uriStr) },
        onSharePdfExternal = { uriStr -> shareExternalPdf(uriStr) },
        onShareExportedSettings = { file -> shareExportedSettingsFile(file) },
      )
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    viewModel.handleIncomingIntent(intent)
  }

  private fun openExternalPdf(uriString: String) {
    val uri = Uri.parse(uriString)
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, "application/pdf")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
      startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      // Fallback to built-in native PdfRenderer preview if device has no external PDF viewer
      viewModel.openSecondaryScreen(SecondaryScreen.PdfPreview(uriString, "PDF Document"))
    }
  }

  private fun shareExternalPdf(uriString: String) {
    val uri = Uri.parse(uriString)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(shareIntent, "Share PDF"))
  }

  private fun shareExportedSettingsFile(file: File) {
    val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
      type = "application/json"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(shareIntent, "Export QuickPDF Settings"))
  }
}

@Composable
private fun QuickPdfRoot(
  viewModel: QuickPdfViewModel,
  onFinishToSourceApp: () -> Unit,
  onOpenPdfExternal: (String) -> Unit,
  onSharePdfExternal: (String) -> Unit,
  onShareExportedSettings: (File) -> Unit,
) {
  val context = LocalContext.current
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val secondaryScreen by viewModel.secondaryScreen.collectAsStateWithLifecycle()
  val isHeadlessShare by viewModel.isShareHeadlessSession.collectAsStateWithLifecycle()
  val activeJob by viewModel.activeJobState.collectAsStateWithLifecycle()
  val pendingPrompt by viewModel.pendingSharePrompt.collectAsStateWithLifecycle()
  val showQuickEditor by viewModel.showQuickSettingsEditor.collectAsStateWithLifecycle()
  val showPasteDialog by viewModel.showPasteLinkDialog.collectAsStateWithLifecycle()
  val renameTarget by viewModel.renameDialogTarget.collectAsStateWithLifecycle()
  val detailTarget by viewModel.detailDialogTarget.collectAsStateWithLifecycle()
  val recentDownloads by viewModel.recentDownloads.collectAsStateWithLifecycle()
  val filteredHistory by viewModel.filteredHistory.collectAsStateWithLifecycle()
  val totalAvailable by viewModel.allHistoryCountAndBytes.collectAsStateWithLifecycle()
  val searchQuery by viewModel.historySearchQuery.collectAsStateWithLifecycle()
  val sortOrder by viewModel.historySortOrder.collectAsStateWithLifecycle()
  val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()
  val selectedImages by viewModel.selectedImages.collectAsStateWithLifecycle()
  val tempCacheBytes by viewModel.tempCacheSizeBytes.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  val uiScope = androidx.compose.runtime.rememberCoroutineScope()

  var hasNotifPermission by remember {
    mutableStateOf(
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else true
    )
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasNotifPermission = granted
  }

  val openExistingFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      viewModel.convertExistingFileUri(uri)
    }
  }

  val pickCustomFolderLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { treeUri ->
    if (treeUri != null) {
      val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      runCatching {
        context.contentResolver.takePersistableUriPermission(treeUri, flags)
      }
      val label = treeUri.lastPathSegment?.substringAfter(':')?.ifBlank { "Selected Folder" } ?: "Selected Folder"
      viewModel.setCustomDirectory(treeUri, label)
    }
  }

  val importSettingsLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      viewModel.importSettingsJsonFromUri(uri)
    }
  }

  LaunchedEffect(Unit) {
    viewModel.events.collect { event ->
      when (event) {
        is UiEvent.ShowSnackbar -> snackbarHostState.showSnackbar(event.message)
        is UiEvent.FinishToSourceApp -> onFinishToSourceApp()
        is UiEvent.OpenPdfExternal -> onOpenPdfExternal(event.uriString)
        is UiEvent.SharePdfExternal -> onSharePdfExternal(event.uriString)
        is UiEvent.ShareExportedSettingsFile -> onShareExportedSettings(event.file)
      }
    }
  }

  QuickPdfTheme(
    themeMode = settings.themeMode,
    dynamicColor = settings.dynamicColors,
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      // Suppress main dashboard completely during headless Instant Save / Quick Settings share flows
      if (!isHeadlessShare) {
        when (val screen = secondaryScreen) {
          is SecondaryScreen.DocumentBrowser -> {
            DocumentBrowserScreen(
              initialUrl = screen.initialUrl,
              settings = settings,
              onCreateStagingPair = { prefix, suffix ->
                viewModel.createBrowserStagingPair(prefix, suffix)
              },
              onSaveStagedPdf = { file, opDir, name, url, isNew ->
                viewModel.saveBrowserStagedPdf(file, opDir, name, url, isNew)
              },
              onDownloadUrlWithSession = { url, cookie, ua ->
                viewModel.downloadBrowserUrlWithSession(url, cookie, ua)
              },
              onShowMessage = { msg ->
                uiScope.launch { snackbarHostState.showSnackbar(msg) }
              },
              onClose = { viewModel.closeSecondaryScreen() }
            )
          }
          is SecondaryScreen.ImagesToPdf -> {
            ImagesToPdfScreen(
              selectedImages = selectedImages,
              onAddImages = { viewModel.addImages(it) },
              onMoveImage = { from, to -> viewModel.moveImage(from, to) },
              onRemoveImage = { viewModel.removeImageAt(it) },
              onClearAll = { viewModel.clearSelectedImages() },
              onConvert = { customName -> viewModel.convertSelectedImagesToPdf(customName) },
              onClose = { viewModel.closeSecondaryScreen() }
            )
          }
          is SecondaryScreen.PdfPreview -> {
            PdfPreviewScreen(
              uriString = screen.uriString,
              title = screen.title,
              onInspectPdf = { viewModel.inspectPdfUri(it) },
              onOpenExternal = { onOpenPdfExternal(it) },
              onShareExternal = { onSharePdfExternal(it) },
              onClose = { viewModel.closeSecondaryScreen() }
            )
          }
          is SecondaryScreen.InfoPage -> {
            InfoDetailScreen(
              type = screen.type,
              onClose = { viewModel.closeSecondaryScreen() }
            )
          }
          null -> {
            Scaffold(
              snackbarHost = { SnackbarHost(snackbarHostState) },
              bottomBar = {
                NavigationBar {
                  NavigationBarItem(
                    selected = selectedTab == MainTab.HOME,
                    onClick = { viewModel.selectTab(MainTab.HOME) },
                    icon = {
                      Icon(
                        imageVector = if (selectedTab == MainTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                        contentDescription = "Home"
                      )
                    },
                    label = { Text("Home") },
                    modifier = Modifier.testTag("nav_tab_home")
                  )
                  NavigationBarItem(
                    selected = selectedTab == MainTab.HISTORY,
                    onClick = { viewModel.selectTab(MainTab.HISTORY) },
                    icon = {
                      Icon(
                        imageVector = QuickPdfIcons.History,
                        contentDescription = "History"
                      )
                    },
                    label = { Text("History") },
                    modifier = Modifier.testTag("nav_tab_history")
                  )
                  NavigationBarItem(
                    selected = selectedTab == MainTab.SETTINGS,
                    onClick = { viewModel.selectTab(MainTab.SETTINGS) },
                    icon = {
                      Icon(
                        imageVector = if (selectedTab == MainTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                        contentDescription = "Settings"
                      )
                    },
                    label = { Text("Settings") },
                    modifier = Modifier.testTag("nav_tab_settings")
                  )
                }
              }
            ) { innerPadding ->
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(innerPadding)
              ) {
                when (selectedTab) {
                  MainTab.HOME -> HomeScreen(
                    settings = settings,
                    recentDownloads = recentDownloads,
                    onOpenHelp = { viewModel.openSecondaryScreen(SecondaryScreen.InfoPage(InfoPageType.HELP)) },
                    onOpenQuickSettings = { viewModel.setShowQuickSettingsEditor(true) },
                    onApplyPreset = { viewModel.applyPreset(it) },
                    onOpenDocumentBrowser = { viewModel.openSecondaryScreen(SecondaryScreen.DocumentBrowser(null)) },
                    onPickExistingFile = {
                      openExistingFileLauncher.launch(arrayOf("application/pdf", "text/html", "text/plain", "image/*"))
                    },
                    onOpenPasteLink = { viewModel.setShowPasteLinkDialog(true) },
                    onOpenImagesToPdf = { viewModel.openSecondaryScreen(SecondaryScreen.ImagesToPdf) },
                    onOpenVirtualPrinterSetup = {
                      viewModel.openSecondaryScreen(SecondaryScreen.InfoPage(InfoPageType.VIRTUAL_PRINTER_SETUP))
                    },
                    onViewAllHistory = { viewModel.selectTab(MainTab.HISTORY) },
                    onOpenPdf = { viewModel.openExternalPdf(it.contentUri) },
                    onPreviewPdf = { viewModel.openSecondaryScreen(SecondaryScreen.PdfPreview(it.contentUri, it.displayName)) },
                    onSharePdf = { viewModel.shareExternalPdf(it.contentUri) },
                    onRenamePdf = { viewModel.requestRename(it) },
                    onDetailsPdf = { viewModel.showDetails(it) }
                  )
                  MainTab.HISTORY -> HistoryScreen(
                    items = filteredHistory,
                    totalAvailableCountAndBytes = totalAvailable,
                    searchQuery = searchQuery,
                    sortOrder = sortOrder,
                    filter = historyFilter,
                    onSearchQueryChange = { viewModel.setHistorySearchQuery(it) },
                    onSortOrderChange = { viewModel.setHistorySortOrder(it) },
                    onFilterChange = { viewModel.setHistoryFilter(it) },
                    onRefreshAvailability = { viewModel.refreshStorageAndHistory() },
                    onOpenPdf = { viewModel.openExternalPdf(it.contentUri) },
                    onPreviewPdf = { viewModel.openSecondaryScreen(SecondaryScreen.PdfPreview(it.contentUri, it.displayName)) },
                    onSharePdf = { viewModel.shareExternalPdf(it.contentUri) },
                    onRenamePdf = { viewModel.requestRename(it) },
                    onDetailsPdf = { viewModel.showDetails(it) },
                    onRemoveFromHistory = { viewModel.removeFromHistoryOnly(it) },
                    onDeleteFileAndHistory = { viewModel.deleteFileAndHistory(it) }
                  )
                  MainTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    tempCacheSizeBytes = tempCacheBytes,
                    hasNotificationPermission = hasNotifPermission,
                    onUpdateSettings = { viewModel.updateSettings(it) },
                    onApplyPreset = { viewModel.applyPreset(it) },
                    onPickCustomFolder = { pickCustomFolderLauncher.launch(null) },
                    onRequestNotificationPermission = {
                      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                      }
                    },
                    onOpenInfoPage = { viewModel.openSecondaryScreen(SecondaryScreen.InfoPage(it)) },
                    onClearHistory = { viewModel.clearAllHistory() },
                    onClearTempFiles = { viewModel.clearTemporaryFiles() },
                    onClearBrowserData = { viewModel.clearBrowserData() },
                    onExportSettings = { viewModel.exportSettingsJson() },
                    onImportSettings = { importSettingsLauncher.launch(arrayOf("application/json", "text/plain")) }
                  )
                }
              }
            }
          }
        }
      }

      // Mode 2 (Quick Settings) & Mode 3 (Always Ask) bottom sheet on incoming Share
      pendingPrompt?.let { prompt ->
        QuickSettingsBottomSheet(
          title = "Save as PDF",
          settings = settings,
          initialFilename = prompt.suggestedFilename,
          isAlwaysAskMode = prompt.isAlwaysAskMode,
          isDefaultSettingsEditor = false,
          onDismiss = { viewModel.cancelSharePrompt() },
          onConfirmSave = { overrides -> viewModel.confirmSharePrompt(overrides) }
        )
      }

      // Home "Change Quick Settings" editor sheet
      if (showQuickEditor) {
        QuickSettingsBottomSheet(
          title = "Default Conversion Settings",
          settings = settings,
          initialFilename = null,
          isAlwaysAskMode = false,
          isDefaultSettingsEditor = true,
          onDismiss = { viewModel.setShowQuickSettingsEditor(false) },
          onConfirmSave = { overrides ->
            viewModel.setShowQuickSettingsEditor(false)
            viewModel.updateSettings { cur ->
              cur.copy(
                paperSize = overrides.paperSize ?: cur.paperSize,
                orientation = overrides.orientation ?: cur.orientation,
                qualityPreset = overrides.qualityPreset ?: cur.qualityPreset,
                storageDestination = overrides.storageDestination ?: cur.storageDestination,
              )
            }
          }
        )
      }

      // Active processing or honest acquisition failure overlay
      activeJob?.let { jobState ->
        ShareProcessingOverlay(
          jobState = jobState,
          onCancel = { viewModel.cancelActiveJob() },
          onOpenVirtualPrinterSetup = {
            viewModel.dismissActiveJobOverlay(returnIfShare = false)
            viewModel.openSecondaryScreen(SecondaryScreen.InfoPage(InfoPageType.VIRTUAL_PRINTER_SETUP))
          },
          onOpenDocumentBrowser = { url ->
            viewModel.dismissActiveJobOverlay(returnIfShare = false)
            viewModel.openSecondaryScreen(SecondaryScreen.DocumentBrowser(url))
          },
          onRetry = { viewModel.retryLastShareJob(allowPlainText = false) },
          onConvertTextToPdf = { viewModel.retryLastShareJob(allowPlainText = true) },
          onOpenSavedPdf = { uriStr ->
            viewModel.dismissActiveJobOverlay(returnIfShare = false)
            onOpenPdfExternal(uriStr)
          },
          onDismissAndReturn = { viewModel.dismissActiveJobOverlay(returnIfShare = true) }
        )
      }

      // Paste Document Link Dialog
      if (showPasteDialog) {
        PasteLinkDialog(
          onDismiss = { viewModel.setShowPasteLinkDialog(false) },
          onSubmit = { url -> viewModel.downloadFromPastedUrl(url) }
        )
      }

      // Rename Document Dialog
      renameTarget?.let { entity ->
        RenamePdfDialog(
          entity = entity,
          onDismiss = { viewModel.dismissRename() },
          onConfirm = { newName -> viewModel.performRename(entity, newName) }
        )
      }

      // Document Details Dialog
      detailTarget?.let { entity ->
        DocumentDetailsDialog(
          entity = entity,
          onDismiss = { viewModel.dismissDetails() },
          onPreview = {
            viewModel.dismissDetails()
            viewModel.openSecondaryScreen(SecondaryScreen.PdfPreview(entity.contentUri, entity.displayName))
          }
        )
      }
    }
  }
}

@Composable
private fun PasteLinkDialog(
  onDismiss: () -> Unit,
  onSubmit: (String) -> Unit,
) {
  var link by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Paste Document Link") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Enter an HTTPS link to a public PDF or webpage. Private authenticated pages should be saved using the Virtual PDF Printer or Document Browser.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
          value = link,
          onValueChange = { link = it },
          placeholder = { Text("https://example.gov/document.pdf") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("paste_link_input")
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSubmit(link.trim()) },
        enabled = link.trim().isNotEmpty(),
        modifier = Modifier.testTag("paste_link_download_button")
      ) {
        Text("Download PDF")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

@Composable
private fun RenamePdfDialog(
  entity: DownloadHistoryEntity,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var name by remember(entity.id) { mutableStateOf(entity.displayName.removeSuffix(".pdf")) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rename PDF") },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("New filename") },
        suffix = { Text(".pdf") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("rename_pdf_input")
      )
    },
    confirmButton = {
      TextButton(
        onClick = { onConfirm(name.trim()) },
        enabled = name.trim().isNotEmpty(),
        modifier = Modifier.testTag("rename_pdf_confirm_button")
      ) {
        Text("Rename")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

@Composable
private fun DocumentDetailsDialog(
  entity: DownloadHistoryEntity,
  onDismiss: () -> Unit,
  onPreview: () -> Unit,
) {
  val dateText = remember(entity.createdAtMillis) {
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(entity.createdAtMillis))
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Document Details") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Name: ${entity.displayName}", style = MaterialTheme.typography.titleSmall)
        Text("Destination: ${entity.destinationLabel}", style = MaterialTheme.typography.bodySmall)
        Text("Pages: ${entity.pageCount} • Size: ${QuickPdfNotificationManager.formatBytes(entity.fileSizeBytes)}", style = MaterialTheme.typography.bodySmall)
        Text("Geometry: ${entity.paperSizeSummary}", style = MaterialTheme.typography.bodySmall)
        Text("Method: ${entity.acquisitionMethod}", style = MaterialTheme.typography.bodySmall)
        Text("Saved at: $dateText", style = MaterialTheme.typography.bodySmall)
        Text("Availability: ${if (entity.fileAvailable) "Available on device" else "Moved or deleted externally"}", style = MaterialTheme.typography.bodySmall)
        Text("Original bytes preserved: ${if (entity.preservedOriginalBytes) "Yes" else "No (transformed/generated)"}", style = MaterialTheme.typography.bodySmall)
        if (!entity.protectionNote.isNullOrBlank()) {
          Text("Protection note: ${entity.protectionNote}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        Text("SHA-256: ${entity.sha256}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    },
    confirmButton = {
      if (entity.fileAvailable) {
        TextButton(onClick = onPreview) { Text("Preview & Inspect") }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    }
  )
}

