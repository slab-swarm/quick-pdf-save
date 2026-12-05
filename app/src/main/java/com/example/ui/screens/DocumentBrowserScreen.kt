package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.components.QuickPdfIcons
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.DocumentTypeDetector
import com.example.engine.HtmlConversionEngine
import com.example.model.QuickPdfSettings
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Method E: Optional lightweight, security-hardened WebView Document Browser.
 * Enables logging in within QuickPDF's own isolated session to download authenticated,
 * POST-generated, popup, or blob: PDF documents when Chrome cannot share raw bytes.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DocumentBrowserScreen(
  initialUrl: String?,
  settings: QuickPdfSettings,
  onCreateStagingPair: (prefix: String, suffix: String) -> Pair<File, File>,
  onSaveStagedPdf: (stagedFile: File, operationDir: File, suggestedName: String?, sourceUrl: String?, isNewlyGenerated: Boolean) -> Unit,
  onDownloadUrlWithSession: (url: String, cookieHeader: String?, userAgent: String?) -> Unit,
  onShowMessage: (String) -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  var urlInput by remember(initialUrl) { mutableStateOf(initialUrl ?: "https://") }
  var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl.orEmpty()) }
  var pageTitle by remember { mutableStateOf("") }
  var loadProgress by remember { mutableIntStateOf(0) }
  var isLoading by remember { mutableStateOf(false) }
  var canGoBack by remember { mutableStateOf(false) }
  var canGoForward by remember { mutableStateOf(false) }
  var sslWarning by remember { mutableStateOf<String?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var pendingUploadCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

  // User-approved file upload chooser (for government forms requiring photo/document upload)
  val fileUploadLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    pendingUploadCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
    pendingUploadCallback = null
  }

  BackHandler {
    val wv = webViewRef
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
    } else {
      onClose()
    }
  }

  DisposableEffect(settings.browserPrivateMode) {
    onDispose {
      webViewRef?.apply {
        stopLoading()
        clearHistory()
        destroy()
      }
      webViewRef = null
      if (settings.browserPrivateMode) {
        runCatching {
          CookieManager.getInstance().removeAllCookies(null)
          CookieManager.getInstance().flush()
          WebStorage.getInstance().deleteAllData()
        }
      }
    }
  }

  // Narrowly scoped, origin-checked, size-limited JS bridge strictly for authorized blob: download capture
  val blobBridge = remember {
    ScopedBlobBridge(
      maxBytes = 25 * 1024 * 1024,
      onBlobCaptured = { bytes, suggestedName, sourceUrl ->
        val (opDir, outFile) = onCreateStagingPair("webview_blob", ".pdf")
        FileOutputStream(outFile).use { it.write(bytes) }
        onSaveStagedPdf(outFile, opDir, suggestedName, sourceUrl, false)
      },
      onBlobError = { msg -> onShowMessage(msg) }
    )
  }

  fun navigateToInput(raw: String) {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return
    val lower = trimmed.lowercase(Locale.ROOT)
    // Strictly block file://, content://, and javascript: navigation from URL bar
    if (lower.startsWith("file:") || lower.startsWith("content:") || lower.startsWith("javascript:")) {
      onShowMessage("Blocked unsafe URL scheme. Only HTTPS websites are allowed.")
      return
    }
    val normalized = when {
      lower.startsWith("https://") -> trimmed
      lower.startsWith("http://") -> trimmed.replaceFirst("http://", "https://")
      else -> "https://$trimmed"
    }
    sslWarning = null
    urlInput = normalized
    webViewRef?.loadUrl(normalized)
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding()
      .navigationBarsPadding()
  ) {
    // Top URL & Navigation Bar
    Surface(tonalElevation = 2.dp) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          IconButton(onClick = onClose, modifier = Modifier.testTag("browser_close_button")) {
            Icon(Icons.Filled.Close, contentDescription = "Close Document Browser")
          }
          OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            singleLine = true,
            placeholder = { Text("Enter HTTPS website URL") },
            keyboardOptions = KeyboardOptions(
              keyboardType = KeyboardType.Uri,
              imeAction = ImeAction.Go
            ),
            keyboardActions = KeyboardActions(onGo = { navigateToInput(urlInput) }),
            modifier = Modifier
              .weight(1f)
              .testTag("browser_url_input")
          )
          IconButton(
            onClick = {
              if (isLoading) webViewRef?.stopLoading() else webViewRef?.reload()
            },
            modifier = Modifier.testTag("browser_reload_stop_button")
          ) {
            Icon(
              imageVector = if (isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
              contentDescription = if (isLoading) "Stop loading" else "Reload page"
            )
          }
        }

        if (isLoading && loadProgress in 1..99) {
          LinearProgressIndicator(
            progress = { loadProgress / 100f },
            modifier = Modifier.fillMaxWidth()
          )
        }

        // Honest isolated session notice
        Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(
              imageVector = QuickPdfIcons.Security,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
              text = if (settings.browserPrivateMode) {
                "Private session • Chrome cookies do not transfer; data clears on close."
              } else {
                "Isolated QuickPDF session • Chrome logins do not transfer automatically."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer
            )
          }
        }

        sslWarning?.let { warn ->
          Surface(color = MaterialTheme.colorScheme.errorContainer) {
            Text(
              text = warn,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
            )
          }
        }
      }
    }

    // Hardened Android WebView
    AndroidView(
      factory = { ctx ->
        WebView.setWebContentsDebuggingEnabled(false)
        WebView(ctx).apply {
          configureHardenedWebView(this)
          addJavascriptInterface(blobBridge, ScopedBlobBridge.BRIDGE_NAME)

          webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
              val uri = request.url ?: return true
              val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
              return when (scheme) {
                "https" -> false
                "http" -> {
                  onShowMessage("Blocked insecure HTTP navigation inside Document Browser.")
                  true
                }
                else -> true // Block file://, content://, intent://, javascript: redirects
              }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
              isLoading = true
              sslWarning = null
              if (!url.isNullOrBlank()) {
                currentUrl = url
                urlInput = url
              }
              canGoBack = view.canGoBack()
              canGoForward = view.canGoForward()
            }

            override fun onPageFinished(view: WebView, url: String?) {
              isLoading = false
              if (!url.isNullOrBlank()) {
                currentUrl = url
                urlInput = url
              }
              pageTitle = view.title.orEmpty()
              canGoBack = view.canGoBack()
              canGoForward = view.canGoForward()
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
              // NEVER ignore SSL errors!
              handler.cancel()
              sslWarning = "Connection blocked: Invalid or untrusted TLS certificate."
            }
          }

          webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
              loadProgress = newProgress
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
              if (!title.isNullOrBlank()) pageTitle = title
            }

            override fun onCreateWindow(
              view: WebView?,
              isDialog: Boolean,
              isUserGesture: Boolean,
              resultMsg: Message?,
            ): Boolean {
              // Handle government portal window.open() popups safely in the same WebView
              val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
              val tempPopup = WebView(ctx).apply {
                configureHardenedWebView(this)
                webViewClient = object : WebViewClient() {
                  override fun shouldOverrideUrlLoading(popupView: WebView, req: WebResourceRequest): Boolean {
                    val targetUrl = req.url?.toString().orEmpty()
                    if (targetUrl.startsWith("https://")) {
                      view?.loadUrl(targetUrl)
                    }
                    popupView.destroy()
                    return true
                  }
                }
              }
              transport.webView = tempPopup
              resultMsg.sendToTarget()
              return true
            }

            override fun onShowFileChooser(
              webView: WebView?,
              filePathCallback: ValueCallback<Array<Uri>>?,
              fileChooserParams: FileChooserParams?,
            ): Boolean {
              pendingUploadCallback?.onReceiveValue(null)
              pendingUploadCallback = filePathCallback
              fileUploadLauncher.launch(arrayOf("application/pdf", "image/*"))
              return true
            }
          }

          setDownloadListener { downloadUrl, userAgent, contentDisposition, _, _ ->
            when {
              downloadUrl.startsWith("blob:", ignoreCase = true) -> {
                val origin = runCatching { Uri.parse(currentUrl).host }.getOrNull().orEmpty()
                val token = blobBridge.authorizeOneShotCapture(origin, currentUrl)
                val safeUrlJson = JSONObject.quote(downloadUrl)
                val safeNameJson = JSONObject.quote(
                  com.example.engine.FilenameGenerator.parseContentDispositionFilename(contentDisposition)
                    ?: pageTitle.ifBlank { "Document" }
                )
                val safeTokenJson = JSONObject.quote(token)
                val js = """
                  (function() {
                    fetch($safeUrlJson)
                      .then(function(r) { return r.blob(); })
                      .then(function(b) {
                        if (b.size > 26214400) {
                          window.${ScopedBlobBridge.BRIDGE_NAME}.onError($safeTokenJson, 'Blob document exceeds 25 MB safe cap.');
                          return;
                        }
                        var reader = new FileReader();
                        reader.onloadend = function() {
                          var res = reader.result || '';
                          var idx = res.indexOf(',');
                          if (idx > 0) {
                            window.${ScopedBlobBridge.BRIDGE_NAME}.onBlobBase64($safeTokenJson, res.substring(idx + 1), $safeNameJson);
                          }
                        };
                        reader.readAsDataURL(b);
                      })
                      .catch(function() {
                        window.${ScopedBlobBridge.BRIDGE_NAME}.onError($safeTokenJson, 'Could not read blob download inside browser.');
                      });
                  })();
                """.trimIndent()
                evaluateJavascript(js, null)
              }
              downloadUrl.startsWith("data:", ignoreCase = true) -> {
                val comma = downloadUrl.indexOf(',')
                if (comma > 5 && downloadUrl.substring(5, comma).contains("base64", ignoreCase = true)) {
                  runCatching {
                    val bytes = Base64.decode(downloadUrl.substring(comma + 1), Base64.DEFAULT)
                    val (opDir, outFile) = onCreateStagingPair("webview_data", ".pdf")
                    outFile.writeBytes(bytes)
                    onSaveStagedPdf(outFile, opDir, pageTitle.ifBlank { "Document" }, currentUrl, false)
                  }.onFailure {
                    onShowMessage("Could not decode data URL download.")
                  }
                }
              }
              downloadUrl.startsWith("https://", ignoreCase = true) -> {
                val cookies = CookieManager.getInstance().getCookie(downloadUrl)
                onDownloadUrlWithSession(downloadUrl, cookies, userAgent)
              }
              else -> {
                onShowMessage("Blocked insecure download link.")
              }
            }
          }

          if (!initialUrl.isNullOrBlank() && initialUrl.startsWith("https://")) {
            loadUrl(initialUrl)
          }
          webViewRef = this
        }
      },
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
    )

    HorizontalDivider()

    // Bottom Browser Action Bar
    Surface(tonalElevation = 2.dp) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        IconButton(onClick = { webViewRef?.goBack() }, enabled = canGoBack) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        IconButton(onClick = { webViewRef?.goForward() }, enabled = canGoForward) {
          Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
        }
        IconButton(
          onClick = {
            runCatching {
              CookieManager.getInstance().removeAllCookies(null)
              CookieManager.getInstance().flush()
              WebStorage.getInstance().deleteAllData()
              webViewRef?.clearCache(true)
            }
            onShowMessage("Cleared browser cookies and site data")
          },
          modifier = Modifier.testTag("browser_clear_data_button")
        ) {
          Icon(QuickPdfIcons.DeleteSweep, contentDescription = "Clear cookies and site data")
        }

        Spacer(modifier = Modifier.weight(1f))

        FilledTonalButton(
          onClick = {
            val wv = webViewRef ?: return@FilledTonalButton
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            if (printManager != null) {
              val jobName = pageTitle.ifBlank { "QuickPDF_Webpage" }
              val adapter = wv.createPrintDocumentAdapter(jobName)
              val attrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()
              printManager.print(jobName, adapter, attrs)
            }
          },
          modifier = Modifier.testTag("browser_system_print_button")
        ) {
          Icon(QuickPdfIcons.Print, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(4.dp))
          Text("Print")
        }

        Button(
          onClick = {
            val wv = webViewRef ?: return@Button
            val url = wv.url ?: return@Button
            if (DocumentTypeDetector.hasPdfPath(url)) {
              onDownloadUrlWithSession(url, CookieManager.getInstance().getCookie(url), wv.settings.userAgentString)
              return@Button
            }
            runCatching {
              val (opDir, outFile) = onCreateStagingPair("webview_capture", ".pdf")
              HtmlConversionEngine.captureLiveWebViewToPdf(wv, outFile, settings)
              onSaveStagedPdf(
                outFile,
                opDir,
                pageTitle.ifBlank { "Webpage_Document" },
                currentUrl.ifBlank { null },
                true
              )
            }.onFailure { err ->
              onShowMessage(err.message ?: "Page is not ready to save yet.")
            }
          },
          modifier = Modifier.testTag("browser_save_pdf_button")
        ) {
          Icon(QuickPdfIcons.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(4.dp))
          Text("Save PDF")
        }
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureHardenedWebView(webView: WebView) {
  webView.settings.apply {
    javaScriptEnabled = true
    domStorageEnabled = true
    allowFileAccess = false
    allowContentAccess = false
    @Suppress("DEPRECATION")
    allowFileAccessFromFileURLs = false
    @Suppress("DEPRECATION")
    allowUniversalAccessFromFileURLs = false
    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    safeBrowsingEnabled = true
    setSupportMultipleWindows(true)
    javaScriptCanOpenWindowsAutomatically = false
    builtInZoomControls = true
    displayZoomControls = false
    loadWithOverviewMode = true
    useWideViewPort = true
  }
  CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
}

/**
 * Narrowly scoped, one-shot token-authenticated JavaScript bridge used ONLY to receive
 * user-initiated blob: PDF downloads inside QuickPDF's own WebView.
 */
private class ScopedBlobBridge(
  private val maxBytes: Int,
  private val onBlobCaptured: (bytes: ByteArray, suggestedName: String, sourceUrl: String?) -> Unit,
  private val onBlobError: (String) -> Unit,
) {
  companion object {
    const val BRIDGE_NAME = "QuickPdfBlobBridge"
  }

  @Volatile
  private var activeToken: String? = null
  @Volatile
  private var activeSourceUrl: String? = null

  fun authorizeOneShotCapture(host: String, sourceUrl: String): String {
    val token = "${host}_${System.nanoTime()}"
    activeToken = token
    activeSourceUrl = sourceUrl
    return token
  }

  @JavascriptInterface
  fun onBlobBase64(token: String?, base64Data: String?, suggestedName: String?) {
    val expected = activeToken
    if (expected.isNullOrBlank() || token != expected) return
    activeToken = null // One-shot token invalidated immediately!

    if (base64Data.isNullOrBlank() || base64Data.length > maxBytes * 2) {
      onBlobError("Blob document is empty or exceeds safe size limit.")
      return
    }
    runCatching {
      val bytes = Base64.decode(base64Data, Base64.DEFAULT)
      if (bytes.isEmpty() || bytes.size > maxBytes) {
        onBlobError("Blob document is empty or exceeds safe size limit.")
        return
      }
      onBlobCaptured(bytes, suggestedName?.take(120).orEmpty(), activeSourceUrl)
    }.onFailure {
      onBlobError("Failed to decode browser blob document.")
    }
  }

  @JavascriptInterface
  fun onError(token: String?, message: String?) {
    val expected = activeToken
    if (expected.isNullOrBlank() || token != expected) return
    activeToken = null
    onBlobError(message?.take(180) ?: "Browser blob download failed.")
  }
}
