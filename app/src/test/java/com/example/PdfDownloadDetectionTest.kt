package com.example

import com.example.engine.DetectedContentType
import com.example.engine.DocumentTypeDetector
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfDownloadDetectionTest {
  @get:Rule val folder = TemporaryFolder()
  private val pdf = "https://ojas.gujarat.gov.in/ojas1/AdvtDetailFiles/SPIPA_202627_3.pdf"
  private val page = "https://example.org/notice"

  @Test fun rejectsSecurityCheckAtPdfUrl() {
    val file = folder.newFile()
    file.writeText("<html><title>Firewall Captcha Authentication</title><body>Security check</body></html>")
    assertEquals(DetectedContentType.HTML_CAPTCHA_PAGE, DocumentTypeDetector.detectDownload(file, pdf, pdf, "text/html", null))
  }

  @Test fun handlesUnrecognizedHtmlAccordingToRequestedDocument() {
    val file = folder.newFile()
    file.writeText("<html><body>Please continue</body></html>")
    fun detect(request: String, final: String, mime: String = "text/html", name: String? = null) =
      DocumentTypeDetector.detectDownload(file, request, final, mime, name)
    val missing = DetectedContentType.EXPECTED_PDF_MISSING
    assertEquals(missing, detect("$pdf?token=123", page))
    assertEquals(missing, detect(page, "$page.PDF#download"))
    assertEquals(missing, detect(page, page, name = "notice.pdf"))
    assertEquals(missing, detect(page, page, mime = "application/pdf"))
    assertEquals(DetectedContentType.HTML_DOCUMENT, detect("$page?next=notice.pdf", page))
  }

  @Test fun picksPdfLinkFromMixedShareAndLeavesImageOnlyShareAlone() {
    assertEquals(pdf, DocumentTypeDetector.sharedPdfUrl(listOf("https://example.org/logo.png", pdf)))
    assertEquals(null, DocumentTypeDetector.sharedPdfUrl(emptyList()))
  }

  @Test fun pastedImageResponseCannotBecomeADocument() {
    val file = folder.newFile()
    file.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 13, 10, 26, 10))
    assertEquals(DetectedContentType.EXPECTED_PDF_MISSING,
      DocumentTypeDetector.detectDownload(file, page, page, "image/png", null, allowImageResponse = false))
    assertEquals(DetectedContentType.IMAGE_PNG,
      DocumentTypeDetector.detectDownload(file, page, page, "image/png", null))
  }

  @Test fun acceptsPdfBytesWithGenericContentType() {
    val file = folder.newFile()
    file.writeText("%PDF-1.7\n")
    assertEquals(DetectedContentType.PDF, DocumentTypeDetector.detectDownload(file, pdf, pdf, "application/octet-stream", null))
  }
}
