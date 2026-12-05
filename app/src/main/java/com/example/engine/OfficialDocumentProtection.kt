package com.example.engine

import com.example.model.ColorMode
import com.example.model.OperationMode
import com.example.model.PageOrientation
import com.example.model.PaperSize
import com.example.model.PdfAnalysis
import com.example.model.QuickPdfSettings
import kotlin.math.abs

data class ProtectionDecision(
  val preserveOriginalBytes: Boolean,
  val reason: String?,
  val requiresUserWarningBeforeTransform: Boolean = false,
)

/**
 * Enforces QuickPDF's mandatory Official Document Protection rules.
 * Digitally signed, encrypted, interactive-form, or already-matching PDFs are preserved byte-for-byte.
 */
object OfficialDocumentProtection {

  private const val DIMENSION_TOLERANCE_PT = 3.5f

  fun evaluate(
    analysis: PdfAnalysis,
    settings: QuickPdfSettings,
    bypassProtectionConfirmed: Boolean = false,
  ): ProtectionDecision {
    // Mode 4: Original Document ALWAYS preserves exact bytes untouched
    if (settings.operationMode == OperationMode.ORIGINAL_DOCUMENT) {
      return ProtectionDecision(
        preserveOriginalBytes = true,
        reason = "Original Document mode active — saved byte-for-byte without modification."
      )
    }

    // Encrypted / password-protected PDFs cannot be safely rewritten without breaking restrictions
    if (analysis.isEncrypted) {
      return ProtectionDecision(
        preserveOriginalBytes = true,
        reason = "Password-protected or encrypted PDF detected — original document preserved untouched."
      )
    }

    // Digitally signed documents: NEVER silently invalidate signatures!
    if (analysis.hasDigitalSignature && !bypassProtectionConfirmed) {
      return ProtectionDecision(
        preserveOriginalBytes = true,
        reason = "Digital signature field detected — original dimensions and bytes preserved to avoid invalidating the signature.",
        requiresUserWarningBeforeTransform = true
      )
    }

    // Check if document already satisfies target settings (no unnecessary re-encoding!)
    if (alreadyMatchesRequestedSettings(analysis, settings)) {
      return ProtectionDecision(
        preserveOriginalBytes = true,
        reason = null // Matches natively; no protection conflict message needed
      )
    }

    // Official Document Protection enabled by default protects vector fidelity, forms, hyperlinks, annotations
    if (settings.officialDocumentProtection && !bypassProtectionConfirmed) {
      if (analysis.hasInteractiveForm) {
        return ProtectionDecision(
          preserveOriginalBytes = true,
          reason = "Interactive PDF form detected — original document preserved under Official Document Protection.",
          requiresUserWarningBeforeTransform = true
        )
      }
      if (analysis.hasAnnotations || analysis.hasHyperlinks) {
        return ProtectionDecision(
          preserveOriginalBytes = true,
          reason = "Annotations or hyperlinks detected — original vector PDF preserved under Official Document Protection.",
          requiresUserWarningBeforeTransform = true
        )
      }
      // Conservative strategy: if PdfRenderer could not inspect page geometry, preserve original bytes
      if (analysis.pageGeometries.isEmpty()) {
        return ProtectionDecision(
          preserveOriginalBytes = true,
          reason = "Original document preserved conservatively under Official Document Protection."
        )
      }
    }

    return ProtectionDecision(
      preserveOriginalBytes = false,
      reason = null
    )
  }

  private fun alreadyMatchesRequestedSettings(
    analysis: PdfAnalysis,
    settings: QuickPdfSettings,
  ): Boolean {
    if (settings.colorMode != ColorMode.ORIGINAL) return false
    if (settings.pageRotationDegrees % 360 != 0) return false
    if (settings.pageRangeSpec.isNotBlank()) return false
    if (settings.paperSize == PaperSize.ORIGINAL) return true

    if (analysis.pageGeometries.isEmpty()) return false
    val (targetW, targetH) = settings.resolvedTargetPageSizePt()
    if (targetW <= 0f || targetH <= 0f) return true

    return analysis.pageGeometries.all { page ->
      val expected = when (settings.orientation) {
        PageOrientation.PORTRAIT -> minOf(targetW, targetH) to maxOf(targetW, targetH)
        PageOrientation.LANDSCAPE -> maxOf(targetW, targetH) to minOf(targetW, targetH)
        PageOrientation.AUTOMATIC, PageOrientation.PRESERVE_ORIGINAL -> {
          if (page.widthPt > page.heightPt) {
            maxOf(targetW, targetH) to minOf(targetW, targetH)
          } else {
            minOf(targetW, targetH) to maxOf(targetW, targetH)
          }
        }
      }
      abs(page.widthPt - expected.first) <= DIMENSION_TOLERANCE_PT &&
        abs(page.heightPt - expected.second) <= DIMENSION_TOLERANCE_PT
    }
  }
}
