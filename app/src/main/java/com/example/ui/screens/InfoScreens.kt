package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.example.ui.components.QuickPdfIcons
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.viewmodel.InfoPageType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoDetailScreen(
  type: InfoPageType,
  onClose: () -> Unit,
) {
  BackHandler { onClose() }
  val context = LocalContext.current

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(type.title) },
        navigationIcon = {
          IconButton(onClick = onClose, modifier = Modifier.testTag("info_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        }
      )
    }
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        when (type) {
          InfoPageType.VIRTUAL_PRINTER_SETUP -> {
            item {
              InfoCard(
                title = "Why use the Virtual PDF Printer?",
                body = "When Chrome displays a government examination form inside an authenticated session, popup window, or private blob: URL, Android prevents other apps from reading Chrome's cookies or memory directly.\n\nQuickPDF registers an official Android PrintService named 'QuickPDF – Save to Downloads' with A4 Portrait defaults so you can print directly from Chrome into your Downloads folder without a second destination-picker step."
              )
            }
            item {
              InfoCard(
                title = "One-Time Setup Steps",
                body = "1. Tap 'Open Android Print Settings' below.\n2. Find 'QuickPDF – Save to Downloads' in the print service list.\n3. Toggle the service ON and confirm.\n4. Return to Chrome whenever you view an authenticated application form.\n5. Tap Menu (⋮) → Share → Print → Select 'QuickPDF – Save to Downloads' → Tap Print.\n6. QuickPDF validates and saves the PDF directly to Internal Storage/Download/."
              )
            }
            item {
              Button(
                onClick = {
                  runCatching {
                    context.startActivity(Intent(Settings.ACTION_PRINT_SETTINGS))
                  }.onFailure {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                  }
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("open_print_settings_button")
              ) {
                Icon(QuickPdfIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Android Print Settings")
              }
            }
            item {
              InfoCard(
                title = "Note on Android Printing UI",
                body = "Android's system print preview screen is controlled by the operating system for user consent and cannot be bypassed silently. Using QuickPDF as your selected printer eliminates the extra folder-selection and filename dialogs while keeping A4 Portrait as the default paper size."
              )
            }
          }

          InfoPageType.TECHNICAL_LIMITATIONS -> {
            item {
              InfoCard(
                title = "Chrome Session & Blob URL Isolation",
                body = "Android's application sandbox strictly prevents any normal app from reading Chrome's private cookies, localStorage, sessionStorage, POST request bodies, or blob: URL memory.\n\nIf Chrome shares a URL instead of the actual PDF bytes, QuickPDF checks whether the URL is publicly accessible over HTTPS. If the server returns a login screen, CAPTCHA, or HTTP 401/403, QuickPDF refuses to save the error page and offers either the Virtual PDF Printer or the built-in Document Browser."
              )
            }
            item {
              InfoCard(
                title = "Why Guided Accessibility Automation Is Excluded",
                body = "Android 14–16 and Samsung One UI enforce Restricted Settings on sideloaded AccessibilityServices and frequently change Chrome and Print Spooler view hierarchies. To preserve security, reliability, and user privacy (zero screen-reading permissions), QuickPDF intentionally excludes Accessibility automation in favor of the official Android PrintService."
              )
            }
            item {
              InfoCard(
                title = "Official Document Protection & Signatures",
                body = "Rewriting or resizing a digitally signed PDF invalidates cryptographic signatures. QuickPDF detects signature fields, encryption dictionaries, interactive AcroForms, and annotations, and preserves those PDFs byte-for-byte with SHA-256 verification. Note: QuickPDF detects the presence of signature structures; full cryptographic certificate-chain verification requires a dedicated signature-validation viewer."
              )
            }
            item {
              InfoCard(
                title = "HTML Webpage Conversion",
                body = "Public HTML documents shared by URL are sanitized and converted locally to searchable multi-page PDFs. Pages that depend on heavy client-side JavaScript or active logins should be saved using QuickPDF's Virtual PDF Printer from Chrome or opened inside QuickPDF's built-in Document Browser."
              )
            }
          }

          InfoPageType.PERMISSIONS -> {
            item {
              InfoCard(
                title = "Least-Privilege Permissions",
                body = "• INTERNET & ACCESS_NETWORK_STATE: Used strictly when downloading an HTTPS document link you explicitly shared/pasted or when you open QuickPDF's optional Document Browser.\n\n• POST_NOTIFICATIONS (Android 13+): Requested only on demand to show completion notifications with Open, Share, and Rename actions. QuickPDF works normally even if notifications are denied.\n\n• Storage: QuickPDF does NOT request MANAGE_EXTERNAL_STORAGE or broad storage access. Saving uses Android's official MediaStore.Downloads API, Storage Access Framework (SAF) for optional custom folders, and Android Photo Picker for Images to PDF."
              )
            }
            item {
              InfoCard(
                title = "100% Local Processing & Privacy",
                body = "• No Firebase, Firestore, Gemini API, or external cloud servers.\n• No analytics, telemetry, crash uploaders, or advertisements.\n• No account creation or sign-in.\n• Android cloud backup is disabled so confidential examination forms and local history never leave your device.\n• Sensitive identifiers (Aadhaar, PAN, phone numbers) are automatically stripped from auto-generated filenames."
              )
            }
          }

          InfoPageType.LICENSES -> {
            item {
              InfoCard(
                title = "Open-Source Libraries & Fonts",
                body = "• Kotlin & Kotlinx Coroutines — Apache License 2.0\n• AndroidX Core, Activity, Lifecycle, Compose, Material 3 — Apache License 2.0\n• AndroidX DataStore Preferences — Apache License 2.0\n• AndroidX Room — Apache License 2.0\n• OkHttp — Apache License 2.0\n• Plus Jakarta Sans — SIL Open Font License 1.1\n• JetBrains Mono — SIL Open Font License 1.1\n\nAll PDF rendering and creation uses native Android SDK APIs (PdfRenderer, PdfDocument, PrintService, MediaStore.Downloads) with zero proprietary or heavy third-party PDF SDKs."
              )
            }
          }

          InfoPageType.HELP -> {
            item {
              InfoCard(
                title = "1. One-Tap Share from Chrome or Files",
                body = "Whenever an app opens a PDF or public document, tap Share → 'QuickPDF – Save as PDF'. In Instant Save mode (default), QuickPDF validates the document, protects digital signatures, saves directly to Internal Storage/Download/, returns to the previous app, and shows a notification."
              )
            }
            item {
              InfoCard(
                title = "2. Authenticated Government Portals (Virtual Printer)",
                body = "If Chrome only shares a private session link or blob URL, enable 'QuickPDF – Save to Downloads' once in Android Print Settings, then use Chrome → Share → Print → QuickPDF – Save to Downloads."
              )
            }
            item {
              InfoCard(
                title = "3. QuickPDF Document Browser",
                body = "Alternatively, open the portal inside QuickPDF's built-in Document Browser, sign in normally, and tap 'Save PDF' or trigger the website's download button directly inside QuickPDF's isolated browser session."
              )
            }
            item {
              InfoCard(
                title = "4. Operation Modes",
                body = "• Instant Save: Zero prompts, direct save to Downloads.\n• Quick Settings: Compact bottom sheet before saving.\n• Always Ask: Choose exact checkboxes to prompt for.\n• Original Document: Byte-for-byte preservation with SHA-256 verification."
              )
            }
          }
        }
        item { Spacer(Modifier.height(12.dp)) }
      }
    }
  }
}

@Composable
private fun InfoCard(title: String, body: String) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
      Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
  }
}
