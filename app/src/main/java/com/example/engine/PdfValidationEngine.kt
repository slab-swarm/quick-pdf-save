package com.example.engine

import com.example.model.PdfAnalysis
import java.io.File

data class ValidationOutcome(
  val isValid: Boolean,
  val analysis: PdfAnalysis,
  val hashMatched: Boolean?,
  val warnings: List<String> = emptyList(),
  val errorMessage: String? = null,
)

/**
 * Validates every PDF before publishing it to Downloads and reporting success to the user.
 * Never trusts filename extensions alone; verifies real PDF structure, non-zero output,
 * SHA-256 byte integrity (for preserved docs), and blank-page anomalies.
 */
object PdfValidationEngine {

  fun validatePdfFile(
    file: File,
    expectedSourceSha256: String? = null,
    checkBlankPages: Boolean = false,
  ): ValidationOutcome {
    if (!file.exists() || file.length() == 0L) {
      return ValidationOutcome(
        isValid = false,
        analysis = PdfMetadataReader.analyze(file, checkBlankPages = false),
        hashMatched = null,
        errorMessage = "Output file is missing or empty (0 bytes)."
      )
    }

    val detectedType = DocumentTypeDetector.detectFromFile(file)
    if (detectedType != DetectedContentType.PDF) {
      return ValidationOutcome(
        isValid = false,
        analysis = PdfMetadataReader.analyze(file, checkBlankPages = false),
        hashMatched = null,
        errorMessage = "Output is not a valid PDF document (detected: ${detectedType.name})."
      )
    }

    val analysis = PdfMetadataReader.analyze(file, checkBlankPages = checkBlankPages)
    if (!analysis.isValidPdfHeader) {
      return ValidationOutcome(
        isValid = false,
        analysis = analysis,
        hashMatched = null,
        errorMessage = "Missing %PDF- header."
      )
    }
    if (!analysis.hasEofMarker) {
      return ValidationOutcome(
        isValid = false,
        analysis = analysis,
        hashMatched = null,
        errorMessage = "PDF is truncated or incomplete (missing %%EOF marker)."
      )
    }
    if (analysis.errorReason != null && !analysis.isEncrypted) {
      return ValidationOutcome(
        isValid = false,
        analysis = analysis,
        hashMatched = null,
        errorMessage = analysis.errorReason
      )
    }
    if (!analysis.isEncrypted && analysis.pageCount <= 0) {
      return ValidationOutcome(
        isValid = false,
        analysis = analysis,
        hashMatched = null,
        errorMessage = "PDF contains zero readable pages."
      )
    }

    val hashMatched = expectedSourceSha256?.let { expected ->
      expected.equals(analysis.sha256, ignoreCase = true)
    }
    if (hashMatched == false) {
      return ValidationOutcome(
        isValid = false,
        analysis = analysis,
        hashMatched = false,
        errorMessage = "SHA-256 integrity mismatch between source PDF and preserved output."
      )
    }

    val warnings = mutableListOf<String>()
    if (analysis.possibleBlankPages.isNotEmpty()) {
      val pageNums = analysis.possibleBlankPages.joinToString(", ") { (it + 1).toString() }
      warnings += "Notice: Page(s) $pageNums appear blank or nearly blank."
    }

    return ValidationOutcome(
      isValid = true,
      analysis = analysis,
      hashMatched = hashMatched,
      warnings = warnings,
    )
  }
}
