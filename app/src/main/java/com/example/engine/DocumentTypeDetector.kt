package com.example.engine

import java.io.File
import java.io.InputStream
import java.net.URI
import java.util.Locale

enum class DetectedContentType {
  PDF,
  HTML_DOCUMENT,
  HTML_LOGIN_OR_AUTH_PAGE,
  HTML_CAPTCHA_PAGE,
  HTML_ERROR_PAGE,
  IMAGE_JPEG,
  IMAGE_PNG,
  IMAGE_WEBP,
  PLAIN_TEXT,
  UNKNOWN_BINARY,
  EXPECTED_PDF_MISSING,
}

/**
 * Classifies content by actual magic bytes and document structure rather than trusting file extensions or MIME headers.
 */
object DocumentTypeDetector {

  private val loginIndicators = listOf(
    "type=\"password\"",
    "type='password'",
    "name=\"password\"",
    "autocomplete=\"current-password\"",
    "sign in to continue",
    "login to continue",
    "session expired",
    "session has expired",
    "please login",
    "please log in",
    "unauthorized access",
    "applicant login",
    "candidate login",
    "user login",
  )

  private val captchaIndicators = listOf(
    "g-recaptcha",
    "h-captcha",
    "cf-turnstile",
    "challenge-platform",
    "verify you are human",
    "enter captcha",
    "security code",
    "captcha_image",
    "firewall captcha authentication",
    "checking your browser",
  )

  private val errorPageIndicators = listOf(
    "404 not found",
    "403 forbidden",
    "401 unauthorized",
    "500 internal server error",
    "502 bad gateway",
    "503 service unavailable",
    "access denied",
    "bad request",
    "page not found",
    "link has expired",
    "download link expired",
  )

  fun hasPdfPath(url: String): Boolean =
    runCatching { URI(url).path?.endsWith(".pdf", ignoreCase = true) == true }.getOrDefault(false)

  fun sharedPdfUrl(urls: List<String>): String? =
    urls.firstOrNull { it.startsWith("https://", ignoreCase = true) && hasPdfPath(it) }

  fun detectDownload(
    file: File,
    requestedUrl: String,
    finalUrl: String,
    mime: String?,
    filename: String?,
    allowImageResponse: Boolean = true,
  ): DetectedContentType {
    val detected = detectFromFile(file)
    when (detected) {
      DetectedContentType.PDF, DetectedContentType.HTML_CAPTCHA_PAGE,
      DetectedContentType.HTML_LOGIN_OR_AUTH_PAGE, DetectedContentType.HTML_ERROR_PAGE -> return detected
      else -> Unit
    }
    if (!allowImageResponse && isImageType(detected)) return DetectedContentType.EXPECTED_PDF_MISSING
    val expectsPdf = hasPdfPath(requestedUrl) || hasPdfPath(finalUrl) ||
      mime.equals("application/pdf", ignoreCase = true) || filename?.endsWith(".pdf", ignoreCase = true) == true
    return if (expectsPdf) DetectedContentType.EXPECTED_PDF_MISSING else detected
  }

  fun detectFromFile(file: File): DetectedContentType {
    if (!file.exists() || file.length() == 0L) return DetectedContentType.UNKNOWN_BINARY
    val sample = ByteArray(minOf(file.length(), 16_384L).toInt())
    file.inputStream().use { input ->
      readFullyUpTo(input, sample)
    }
    return detectFromBytes(sample)
  }

  fun detectFromBytes(bytes: ByteArray): DetectedContentType {
    if (bytes.isEmpty()) return DetectedContentType.UNKNOWN_BINARY

    // PDF magic header can appear within first 1024 bytes per PDF specification
    val headerLimit = minOf(bytes.size, 1024)
    if (containsPdfHeader(bytes, headerLimit)) {
      return DetectedContentType.PDF
    }

    // PNG: 89 50 4E 47 0D 0A 1A 0A
    if (bytes.size >= 8 &&
      bytes[0] == 0x89.toByte() &&
      bytes[1] == 0x50.toByte() &&
      bytes[2] == 0x4E.toByte() &&
      bytes[3] == 0x47.toByte()
    ) {
      return DetectedContentType.IMAGE_PNG
    }

    // JPEG: FF D8 FF
    if (bytes.size >= 3 &&
      bytes[0] == 0xFF.toByte() &&
      bytes[1] == 0xD8.toByte() &&
      bytes[2] == 0xFF.toByte()
    ) {
      return DetectedContentType.IMAGE_JPEG
    }

    // WebP: RIFF....WEBP
    if (bytes.size >= 12 &&
      bytes[0] == 'R'.code.toByte() &&
      bytes[1] == 'I'.code.toByte() &&
      bytes[2] == 'F'.code.toByte() &&
      bytes[3] == 'F'.code.toByte() &&
      bytes[8] == 'W'.code.toByte() &&
      bytes[9] == 'E'.code.toByte() &&
      bytes[10] == 'B'.code.toByte() &&
      bytes[11] == 'P'.code.toByte()
    ) {
      return DetectedContentType.IMAGE_WEBP
    }

    // Inspect text/HTML safely
    val textSample = String(bytes, 0, minOf(bytes.size, 16_384), Charsets.UTF_8)
    val trimmedLower = textSample.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase(Locale.ROOT)
    val looksLikeHtml = trimmedLower.startsWith("<!doctype html") ||
      trimmedLower.startsWith("<html") ||
      trimmedLower.startsWith("<head") ||
      trimmedLower.startsWith("<body") ||
      trimmedLower.contains("<html") ||
      trimmedLower.contains("<body") ||
      (trimmedLower.contains("<div") && trimmedLower.contains("</div>")) ||
      (trimmedLower.contains("<title>") && trimmedLower.contains("</title>"))

    if (looksLikeHtml) {
      return classifyHtmlSample(trimmedLower)
    }

    // Check whether sample is printable UTF-8 text
    val nonPrintable = bytes.take(1024).count { b ->
      val u = b.toInt() and 0xFF
      u == 0 || (u < 0x09) || (u in 0x0E..0x1F)
    }
    return if (nonPrintable <= 4) {
      DetectedContentType.PLAIN_TEXT
    } else {
      DetectedContentType.UNKNOWN_BINARY
    }
  }

  fun classifyHtmlSample(lowerHtml: String): DetectedContentType {
    if (captchaIndicators.any { lowerHtml.contains(it) }) {
      return DetectedContentType.HTML_CAPTCHA_PAGE
    }
    val hasPasswordInput = lowerHtml.contains("type=\"password\"") || lowerHtml.contains("type='password'")
    val loginHits = loginIndicators.count { lowerHtml.contains(it) }
    if (hasPasswordInput || loginHits >= 2) {
      return DetectedContentType.HTML_LOGIN_OR_AUTH_PAGE
    }
    val titleText = extractHtmlTitle(lowerHtml)?.lowercase(Locale.ROOT).orEmpty()
    if (errorPageIndicators.any { titleText.contains(it) } ||
      (lowerHtml.length < 4096 && errorPageIndicators.any { lowerHtml.contains(it) })
    ) {
      return DetectedContentType.HTML_ERROR_PAGE
    }
    return DetectedContentType.HTML_DOCUMENT
  }

  fun extractHtmlTitle(html: String): String? {
    val match = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
      .find(html) ?: return null
    return match.groupValues[1]
      .replace(Regex("\\s+"), " ")
      .replace("&amp;", "&")
      .replace("&nbsp;", " ")
      .trim()
      .take(120)
      .takeIf { it.isNotBlank() }
  }

  fun containsPdfHeader(bytes: ByteArray, limit: Int = bytes.size): Boolean {
    val maxStart = minOf(bytes.size, limit) - 5
    if (maxStart < 0) return false
    for (i in 0..maxStart) {
      if (bytes[i] == '%'.code.toByte() &&
        bytes[i + 1] == 'P'.code.toByte() &&
        bytes[i + 2] == 'D'.code.toByte() &&
        bytes[i + 3] == 'F'.code.toByte() &&
        bytes[i + 4] == '-'.code.toByte()
      ) {
        return true
      }
    }
    return false
  }

  fun isImageType(type: DetectedContentType): Boolean =
    type == DetectedContentType.IMAGE_JPEG ||
      type == DetectedContentType.IMAGE_PNG ||
      type == DetectedContentType.IMAGE_WEBP

  private fun readFullyUpTo(input: InputStream, buffer: ByteArray): Int {
    var offset = 0
    while (offset < buffer.size) {
      val read = input.read(buffer, offset, buffer.size - offset)
      if (read <= 0) break
      offset += read
    }
    return offset
  }
}
