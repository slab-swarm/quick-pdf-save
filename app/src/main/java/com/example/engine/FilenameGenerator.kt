package com.example.engine

import com.example.model.DateFormatOption
import com.example.model.FilenameTemplate
import java.net.URI
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates sanitized, privacy-safe PDF filenames following the strict 6-level priority order.
 * Never embeds sensitive numbers (Aadhaar, PAN, phone, OTP, passwords) into automatic filenames.
 */
object FilenameGenerator {

  private const val MAX_BASE_LENGTH = 80

  // Sensitive patterns stripped if accidentally present in webpage titles or URLs
  private val aadhaarPattern = Regex("\\b\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4}\\b")
  private val panPattern = Regex("\\b[A-Z]{5}\\d{4}[A-Z]\\b")
  private val phonePattern = Regex("\\b(?:\\+?91[\\s-]?)?[6-9]\\d{9}\\b")
  private val longIdPattern = Regex("\\b\\d{10,}\\b")
  private val controlCharsRegex = Regex("[\\p{Cc}\\p{Cf}\\u202A-\\u202E\\u2066-\\u2069]")
  private val illegalCharsRegex = Regex("[\\\\/:*?\"<>|\\r\\n\\t]+")
  private val multiUnderscoreRegex = Regex("_+")
  private val multiSpaceRegex = Regex("\\s+")

  data class FilenameInputs(
    val userOverrideName: String? = null,
    val serverFilename: String? = null,
    val sharedDisplayName: String? = null,
    val pdfTitleMetadata: String? = null,
    val webpageTitle: String? = null,
    val sourceUrl: String? = null,
    val template: FilenameTemplate = FilenameTemplate.AUTOMATIC,
    val dateFormat: DateFormatOption = DateFormatOption.YYYYMMDD,
    val nowMillis: Long = System.currentTimeMillis(),
  )

  fun generate(inputs: FilenameInputs): String {
    val dateStr = formatDate(inputs.nowMillis, inputs.dateFormat.pattern)
    val timeStr = formatDate(inputs.nowMillis, "HHmmss")
    val dateTimeStr = "${dateStr}_$timeStr"
    val domain = extractSafeDomain(inputs.sourceUrl)

    // User explicit override takes top priority (still sanitized for filesystem safety)
    if (!inputs.userOverrideName.isNullOrBlank()) {
      return ensurePdfExtension(sanitizeBaseName(inputs.userOverrideName, stripSensitive = false))
    }

    // 6-level automatic naming priority
    val rawTitle = pickBestTitle(inputs)
    val sanitizedTitle = rawTitle?.let { sanitizeBaseName(it, stripSensitive = true) }?.takeIf { it.isNotBlank() }

    val base = when (inputs.template) {
      FilenameTemplate.AUTOMATIC -> {
        sanitizedTitle
          ?: if (!domain.isNullOrBlank()) "${domain}_$dateStr" else "Document_$dateTimeStr"
      }
      FilenameTemplate.TITLE_DATE -> {
        val t = sanitizedTitle ?: domain ?: "Document"
        "${t}_$dateStr"
      }
      FilenameTemplate.TITLE_DATETIME -> {
        val t = sanitizedTitle ?: domain ?: "Document"
        "${t}_$dateTimeStr"
      }
      FilenameTemplate.DOMAIN_DATE -> {
        val d = domain ?: sanitizedTitle ?: "Document"
        "${d}_$dateStr"
      }
    }

    return ensurePdfExtension(sanitizeBaseName(base, stripSensitive = false))
  }

  private fun pickBestTitle(inputs: FilenameInputs): String? {
    val candidates = listOf(
      inputs.serverFilename,
      inputs.sharedDisplayName,
      inputs.pdfTitleMetadata,
      inputs.webpageTitle,
    )
    for (candidate in candidates) {
      val cleaned = candidate?.trim()
      if (!cleaned.isNullOrBlank() && !isGenericJunkTitle(cleaned)) {
        return cleaned
      }
    }
    return null
  }

  private fun isGenericJunkTitle(raw: String): Boolean {
    val lower = raw.lowercase(Locale.ROOT).removeSuffix(".pdf").trim()
    return lower.isBlank() ||
      lower in setOf("untitled", "document", "download", "file", "blob", "about:blank", "pdf", "print", "view")
  }

  /**
   * Parses RFC 5987 (filename*=UTF-8''...) and standard Content-Disposition filename parameters.
   */
  fun parseContentDispositionFilename(header: String?): String? {
    if (header.isNullOrBlank()) return null
    // Prefer RFC 5987 filename*=UTF-8''...
    val extMatch = Regex("filename\\*\\s*=\\s*(?:UTF-8|utf-8)?'[^']*'([^;\\r\\n]+)").find(header)
    if (extMatch != null) {
      val encoded = extMatch.groupValues[1].trim().trim('"')
      val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
      if (!decoded.isNullOrBlank()) return decoded
    }
    val stdMatch = Regex("filename\\s*=\\s*\"?([^\";\\r\\n]+)\"?").find(header)
    return stdMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
  }

  /**
   * Resolves duplicate filenames using "Application.pdf" -> "Application (1).pdf" -> "Application (2).pdf".
   */
  fun nextDuplicateName(baseFilenameWithExt: String, existsCheck: (String) -> Boolean): String {
    val clean = ensurePdfExtension(sanitizeBaseName(baseFilenameWithExt, stripSensitive = false))
    if (!existsCheck(clean)) return clean
    val stem = clean.removeSuffix(".pdf")
    for (index in 1..999) {
      val candidate = "$stem ($index).pdf"
      if (!existsCheck(candidate)) return candidate
    }
    return "${stem}_${System.currentTimeMillis()}.pdf"
  }

  /**
   * Sanitizes against path traversal, control characters, misleading double extensions,
   * repeated .pdf suffixes, illegal filesystem chars, and excessive length.
   */
  fun sanitizeBaseName(raw: String, stripSensitive: Boolean = true): String {
    var name = raw.trim()
    // Strip path traversal or directory separators — keep only last path segment
    name = name.substringAfterLast('/').substringAfterLast('\\')
    // Remove URL query/fragment if leaked
    name = name.substringBefore('?').substringBefore('#')
    // Remove Unicode control & BiDi override characters (prevents RLO extension spoofing)
    name = controlCharsRegex.replace(name, "")
    // Strip dot-dot traversal sequences
    name = name.replace("..", "_")
    // Remove repeated trailing extensions (.pdf.pdf, .html, .exe, .apk, .js, etc.)
    var changed = true
    while (changed) {
      val before = name
      name = name.replace(
        Regex("\\.(pdf|html|htm|xhtml|php|aspx|jsp|txt|bin|exe|apk|sh|js|tmp|download)$", RegexOption.IGNORE_CASE),
        ""
      )
      changed = before != name
    }

    if (stripSensitive) {
      name = aadhaarPattern.replace(name, "")
      name = panPattern.replace(name, "")
      name = phonePattern.replace(name, "")
      name = longIdPattern.replace(name, "")
    }

    // Replace illegal filename characters with underscore
    name = illegalCharsRegex.replace(name, "_")
    name = multiSpaceRegex.replace(name, "_")
    name = multiUnderscoreRegex.replace(name, "_")
    name = name.trim('_', '.', ' ', '-')

    if (name.length > MAX_BASE_LENGTH) {
      name = name.take(MAX_BASE_LENGTH).trimEnd('_', '.', ' ', '-')
    }
    return name.ifBlank { "Document_${formatDate(System.currentTimeMillis(), "yyyyMMdd_HHmmss")}" }
  }

  fun ensurePdfExtension(baseName: String): String {
    val stripped = baseName.replace(Regex("(\\.pdf)+$", RegexOption.IGNORE_CASE), "").trim()
    val safeStem = stripped.ifBlank { "Document" }
    return "$safeStem.pdf"
  }

  private fun extractSafeDomain(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return runCatching {
      val host = URI(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return null
      host.replace(Regex("[^a-z0-9.-]"), "_").take(32).ifBlank { null }
    }.getOrNull()
  }

  private fun formatDate(millis: Long, pattern: String): String {
    return SimpleDateFormat(pattern, Locale.US).format(Date(millis))
  }
}
