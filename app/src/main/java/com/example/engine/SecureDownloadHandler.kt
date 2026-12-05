package com.example.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import com.example.model.AcquisitionFailure
import com.example.model.FailureCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.coroutineContext

sealed class DownloadOutcome {
  data class Success(
    val stagedFile: File,
    val finalUrl: String,
    val contentType: String?,
    val serverFilename: String?,
    val bytesDownloaded: Long,
  ) : DownloadOutcome()

  data class Failure(val failure: AcquisitionFailure) : DownloadOutcome()
}

/**
 * Bounded, TLS-strict, SSRF-protected HTTPS downloader built on OkHttp.
 * Handles redirects safely (prevents loops and HTTPS->HTTP downgrades), chunked responses,
 * unknown Content-Length, international Content-Disposition filenames, and size caps.
 */
class SecureDownloadHandler(
  private val context: Context,
  private val maxDownloadBytes: Long = 60L * 1024L * 1024L,
  private val maxRedirects: Int = 6,
) {

  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .build()

  suspend fun downloadToFile(
    rawUrl: String,
    targetFile: File,
    cookieHeader: String? = null,
    userAgent: String? = null,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
  ): DownloadOutcome = withContext(Dispatchers.IO) {
    val trimmed = rawUrl.trim()

    // Explicit scheme validation
    val initialUri = runCatching { URI(trimmed) }.getOrNull()
      ?: return@withContext DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.UNSUPPORTED_INPUT,
          title = "Invalid link",
          explanation = "The shared text is not a valid web address."
        )
      )

    val initialScheme = initialUri.scheme?.lowercase(Locale.ROOT).orEmpty()
    if (initialScheme == "blob") {
      return@withContext DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.CHROME_BLOB_OR_SESSION,
          title = "Document unavailable directly",
          explanation = "Chrome shared a private temporary blob link rather than the actual PDF file. Android blocks other apps from reading Chrome's private session data.",
          canOfferVirtualPrinter = true,
          canOfferDocumentBrowser = true,
        )
      )
    }

    if (initialScheme == "http") {
      return@withContext DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.TLS_SECURITY_ERROR,
          title = "Insecure HTTP link blocked",
          explanation = "QuickPDF blocks unencrypted HTTP downloads by default to protect sensitive documents. Try an HTTPS link or open the portal via Chrome's Virtual PDF Printer.",
          sourceUrlForBrowser = trimmed.replaceFirst("http://", "https://"),
          canOfferVirtualPrinter = true,
          canOfferDocumentBrowser = true,
        )
      )
    }

    if (initialScheme != "https") {
      return@withContext DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.UNSUPPORTED_INPUT,
          title = "Unsupported link scheme",
          explanation = "QuickPDF only retrieves documents over secure HTTPS links (blocked scheme: $initialScheme)."
        )
      )
    }

    if (!isNetworkAvailable()) {
      return@withContext DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.NETWORK_UNAVAILABLE,
          title = "No internet connection",
          explanation = "Connect to Wi-Fi or mobile data and retry downloading this document.",
          canOfferRetry = true
        )
      )
    }

    var currentUrl = trimmed
    val visitedUrls = linkedSetOf<String>()
    var redirectCount = 0

    return@withContext try {
      while (redirectCount <= maxRedirects) {
        coroutineContext.ensureActive()

        if (!visitedUrls.add(currentUrl)) {
          return@withContext DownloadOutcome.Failure(
            AcquisitionFailure(
              category = FailureCategory.NETWORK_ERROR,
              title = "Redirect loop detected",
              explanation = "The website redirected repeatedly without providing a document.",
              sourceUrlForBrowser = trimmed,
              canOfferVirtualPrinter = true,
              canOfferDocumentBrowser = true,
            )
          )
        }

        val currentUri = URI(currentUrl)
        val scheme = currentUri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (scheme != "https") {
          return@withContext DownloadOutcome.Failure(
            AcquisitionFailure(
              category = FailureCategory.TLS_SECURITY_ERROR,
              title = "Blocked insecure redirect",
              explanation = "The server attempted an HTTPS-to-${scheme.uppercase(Locale.ROOT)} downgrade, which QuickPDF blocked for your security.",
              canOfferVirtualPrinter = true
            )
          )
        }

        val host = currentUri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isBlank() || isPrivateOrBlockedHost(host)) {
          return@withContext DownloadOutcome.Failure(
            AcquisitionFailure(
              category = FailureCategory.UNSUPPORTED_INPUT,
              title = "Local or private address blocked",
              explanation = "For security, QuickPDF does not fetch documents from local or private network addresses."
            )
          )
        }

        val reqBuilder = Request.Builder()
          .url(currentUrl)
          .header("Accept", "application/pdf, text/html;q=0.9, application/xhtml+xml;q=0.8, */*;q=0.5")
        if (!userAgent.isNullOrBlank()) {
          reqBuilder.header("User-Agent", userAgent)
        }
        // WebView selected cookieHeader for the initial URL only.
        val requestCookies = if (redirectCount > 0 && cookieHeader != null) {
          CookieManager.getInstance().getCookie(currentUrl)
        } else {
          cookieHeader
        }
        if (!requestCookies.isNullOrBlank()) {
          reqBuilder.header("Cookie", requestCookies)
        }

        val call = client.newCall(reqBuilder.build())
        val response = call.execute()

        response.use { resp ->
          val code = resp.code
          if (code in setOf(301, 302, 303, 307, 308)) {
            val location = resp.header("Location")
            if (location.isNullOrBlank() || redirectCount >= maxRedirects) {
              return@withContext DownloadOutcome.Failure(
                AcquisitionFailure(
                  category = FailureCategory.NETWORK_ERROR,
                  title = "Too many redirects",
                  explanation = "The document link redirected too many times before delivering a file.",
                  sourceUrlForBrowser = trimmed,
                  canOfferVirtualPrinter = true,
                  canOfferDocumentBrowser = true,
                )
              )
            }
            val resolved = currentUri.resolve(location).toString()
            currentUrl = resolved
            redirectCount++
            return@use
          }

          if (code == 401 || code == 403) {
            return@withContext DownloadOutcome.Failure(
              AcquisitionFailure(
                category = FailureCategory.AUTH_OR_LOGIN_REQUIRED,
                title = "Login or session required",
                explanation = "The website returned HTTP $code because this document requires your active browser login session. Chrome's session cookies cannot be read by other apps.",
                sourceUrlForBrowser = trimmed,
                canOfferVirtualPrinter = true,
                canOfferDocumentBrowser = true,
              )
            )
          }

          if (code == 404 || code == 410) {
            return@withContext DownloadOutcome.Failure(
              AcquisitionFailure(
                category = FailureCategory.NETWORK_ERROR,
                title = "Document link expired or missing",
                explanation = "The server returned HTTP $code. Temporary application download links often expire quickly or work only inside the original browser tab.",
                sourceUrlForBrowser = trimmed,
                canOfferVirtualPrinter = true,
                canOfferDocumentBrowser = true,
              )
            )
          }

          if (code == 429) {
            return@withContext DownloadOutcome.Failure(
              AcquisitionFailure(
                category = FailureCategory.NETWORK_ERROR,
                title = "Server rate limit reached",
                explanation = "The server returned HTTP 429 (too many requests). Wait a moment and retry, or save via Chrome's Virtual PDF Printer.",
                canOfferVirtualPrinter = true,
                canOfferRetry = true
              )
            )
          }

          if (!resp.isSuccessful) {
            return@withContext DownloadOutcome.Failure(
              AcquisitionFailure(
                category = FailureCategory.NETWORK_ERROR,
                title = "Server returned HTTP $code",
                explanation = "The website could not deliver the document (HTTP $code). If the document is already visible in Chrome, print it to QuickPDF instead.",
                sourceUrlForBrowser = trimmed,
                canOfferVirtualPrinter = true,
                canOfferDocumentBrowser = true,
                canOfferRetry = true
              )
            )
          }

          val body = resp.body ?: return@withContext DownloadOutcome.Failure(
            AcquisitionFailure(
              category = FailureCategory.NETWORK_ERROR,
              title = "Empty server response",
              explanation = "The server returned an empty response body.",
              canOfferRetry = true
            )
          )

          val declaredLength = body.contentLength()
          if (declaredLength > maxDownloadBytes) {
            return@withContext DownloadOutcome.Failure(
              AcquisitionFailure(
                category = FailureCategory.SIZE_LIMIT_EXCEEDED,
                title = "Document exceeds size limit",
                explanation = "The file size exceeds QuickPDF's safe download limit (${maxDownloadBytes / (1024 * 1024)} MB)."
              )
            )
          }

          var downloaded = 0L
          val buf = ByteArray(16_384)
          body.byteStream().use { input ->
            FileOutputStream(targetFile).use { output ->
              while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                downloaded += read
                if (downloaded > maxDownloadBytes) {
                  throw SizeLimitExceededException("Download exceeded safe limit.")
                }
                output.write(buf, 0, read)
                onProgress(downloaded, declaredLength)
              }
              output.flush()
            }
          }

          val contentDisposition = resp.header("Content-Disposition")
          val serverFilename = FilenameGenerator.parseContentDispositionFilename(contentDisposition)
          val contentType = resp.header("Content-Type")?.substringBefore(';')?.trim()

          return@withContext DownloadOutcome.Success(
            stagedFile = targetFile,
            finalUrl = currentUrl,
            contentType = contentType,
            serverFilename = serverFilename,
            bytesDownloaded = downloaded,
          )
        }
      }
      DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.NETWORK_ERROR,
          title = "Too many redirects",
          explanation = "The document link redirected too many times before delivering a file.",
          sourceUrlForBrowser = trimmed,
          canOfferVirtualPrinter = true,
          canOfferDocumentBrowser = true,
        )
      )
    } catch (_: SizeLimitExceededException) {
      targetFile.delete()
      DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.SIZE_LIMIT_EXCEEDED,
          title = "Document exceeds size limit",
          explanation = "Download was stopped because it exceeded QuickPDF's safe size limit (${maxDownloadBytes / (1024 * 1024)} MB)."
        )
      )
    } catch (_: SSLException) {
      targetFile.delete()
      DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.TLS_SECURITY_ERROR,
          title = "TLS certificate error",
          explanation = "QuickPDF refused to connect because the website's security certificate could not be verified."
        )
      )
    } catch (_: SocketTimeoutException) {
      targetFile.delete()
      DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.NETWORK_ERROR,
          title = "Connection timed out",
          explanation = "The server took too long to respond. Retry when your connection stabilizes, or print the open document to QuickPDF.",
          sourceUrlForBrowser = trimmed,
          canOfferVirtualPrinter = true,
          canOfferRetry = true
        )
      )
    } catch (_: IOException) {
      targetFile.delete()
      DownloadOutcome.Failure(
        AcquisitionFailure(
          category = FailureCategory.NETWORK_ERROR,
          title = "Download interrupted",
          explanation = "The network connection was interrupted before the complete document finished downloading.",
          sourceUrlForBrowser = trimmed,
          canOfferVirtualPrinter = true,
          canOfferRetry = true
        )
      )
    }
  }

  fun isPrivateOrBlockedHost(host: String): Boolean = Companion.isPrivateOrBlockedHost(host)

  private fun isNetworkAvailable(): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  private class SizeLimitExceededException(message: String) : IOException(message)

  companion object {
    fun isPrivateOrBlockedHost(host: String): Boolean {
      val lower = host.lowercase(Locale.ROOT).trim('[', ']')
      if (lower.isBlank() || lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".internal")) {
        return true
      }
      return runCatching {
        val addresses = InetAddress.getAllByName(lower)
        addresses.any { addr ->
          addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress ||
            isCgnatIpv4(addr) ||
            isUniqueLocalIpv6(addr)
        }
      }.getOrDefault(false)
    }

    private fun isCgnatIpv4(addr: InetAddress): Boolean {
      val bytes = addr.address
      if (bytes.size != 4) return false
      val b0 = bytes[0].toInt() and 0xFF
      val b1 = bytes[1].toInt() and 0xFF
      return b0 == 100 && (b1 in 64..127) // 100.64.0.0/10
    }

    private fun isUniqueLocalIpv6(addr: InetAddress): Boolean {
      val bytes = addr.address
      if (bytes.size != 16) return false
      val first = bytes[0].toInt() and 0xFF
      return (first and 0xFE) == 0xFC // fc00::/7
    }
  }
}
