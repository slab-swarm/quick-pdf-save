package com.example

import com.example.engine.DetectedContentType
import com.example.engine.DocumentTypeDetector
import com.example.engine.FilenameGenerator
import com.example.engine.HtmlConversionEngine
import com.example.engine.OfficialDocumentProtection
import com.example.engine.PdfTransformationEngine
import com.example.model.ColorMode
import com.example.model.DateFormatOption
import com.example.model.DimensionUnit
import com.example.model.FilenameTemplate
import com.example.model.OperationMode
import com.example.model.PageOrientation
import com.example.model.PaperSize
import com.example.model.PdfAnalysis
import com.example.model.PdfPageGeometry
import com.example.model.QuickPdfSettings
import com.example.model.ScalingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class QuickPdfEngineUnitTest {

  @Test
  fun `filename generator follows 6-level priority and strips sensitive PII`() {
    val withServer = FilenameGenerator.generate(
      FilenameGenerator.FilenameInputs(
        serverFilename = "Admit_Card_2026.pdf",
        sharedDisplayName = "other.pdf",
        pdfTitleMetadata = "Ignored",
        webpageTitle = "Portal"
      )
    )
    assertEquals("Admit_Card_2026.pdf", withServer)

    // Sensitive Aadhaar / PAN / Phone stripped automatically
    val sanitized = FilenameGenerator.generate(
      FilenameGenerator.FilenameInputs(
        webpageTitle = "Exam Application 1234 5678 9012 ABCDE1234F 9876543210"
      )
    )
    assertFalse(sanitized.contains("1234"))
    assertFalse(sanitized.contains("ABCDE1234F"))
    assertFalse(sanitized.contains("9876543210"))
    assertTrue(sanitized.endsWith(".pdf"))
  }

  @Test
  fun `filename generator neutralizes path traversal and double extensions`() {
    val dangerous = FilenameGenerator.sanitizeBaseName("../../etc/passwd.pdf.pdf.exe")
    assertFalse(dangerous.contains(".."))
    assertFalse(dangerous.contains("/"))
    assertFalse(dangerous.endsWith(".exe"))
    assertEquals("passwd.pdf", FilenameGenerator.ensurePdfExtension(dangerous))
  }

  @Test
  fun `filename generator parses RFC 5987 international Content-Disposition`() {
    val header = "attachment; filename=\"fallback.pdf\"; filename*=UTF-8''Examination%20Receipt%202026.pdf"
    assertEquals("Examination Receipt 2026.pdf", FilenameGenerator.parseContentDispositionFilename(header))
  }

  @Test
  fun `duplicate filename numbering increments cleanly without overwriting`() {
    val existing = setOf("Application.pdf", "Application (1).pdf")
    val next = FilenameGenerator.nextDuplicateName("Application.pdf") { it in existing }
    assertEquals("Application (2).pdf", next)
  }

  @Test
  fun `filename templates apply date formatting`() {
    val fixedMillis = 1764940800000L // 2025-12-05 UTC
    val out = FilenameGenerator.generate(
      FilenameGenerator.FilenameInputs(
        webpageTitle = "Recruitment_Form",
        template = FilenameTemplate.TITLE_DATE,
        dateFormat = DateFormatOption.YYYY_MM_DD,
        nowMillis = fixedMillis,
      )
    )
    assertTrue(out.startsWith("Recruitment_Form_2025-12-"))
    assertTrue(out.endsWith(".pdf"))
  }

  @Test
  fun `document type detector classifies PDF, images, login, CAPTCHA, and error HTML accurately`() {
    assertEquals(DetectedContentType.PDF, DocumentTypeDetector.detectFromBytes("%PDF-1.7\n1 0 obj".toByteArray()))
    assertEquals(DetectedContentType.IMAGE_PNG, DocumentTypeDetector.detectFromBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
    assertEquals(DetectedContentType.IMAGE_JPEG, DocumentTypeDetector.detectFromBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))

    val loginHtml = "<html><head><title>Portal Login</title></head><body><form><input type=\"password\" name=\"pw\"></form></body></html>"
    assertEquals(DetectedContentType.HTML_LOGIN_OR_AUTH_PAGE, DocumentTypeDetector.detectFromBytes(loginHtml.toByteArray()))

    val captchaHtml = "<html><body><div class=\"g-recaptcha\">Verify you are human</div></body></html>"
    assertEquals(DetectedContentType.HTML_CAPTCHA_PAGE, DocumentTypeDetector.detectFromBytes(captchaHtml.toByteArray()))

    val errHtml = "<html><head><title>404 Not Found</title></head><body>Page not found</body></html>"
    assertEquals(DetectedContentType.HTML_ERROR_PAGE, DocumentTypeDetector.detectFromBytes(errHtml.toByteArray()))

    val validHtml = "<html><head><title>Confirmation Receipt</title></head><body><h1>Application Submitted</h1><p>Status: Confirmed</p></body></html>"
    assertEquals(DetectedContentType.HTML_DOCUMENT, DocumentTypeDetector.detectFromBytes(validHtml.toByteArray()))
  }

  @Test
  fun `official document protection preserves digitally signed Letter PDF byte-for-byte`() {
    val signedLetter = PdfAnalysis(
      isValidPdfHeader = true,
      hasEofMarker = true,
      isEncrypted = false,
      hasDigitalSignature = true,
      hasInteractiveForm = false,
      hasAnnotations = false,
      hasHyperlinks = false,
      pageCount = 2,
      pageGeometries = listOf(PdfPageGeometry(0, 612f, 792f), PdfPageGeometry(1, 612f, 792f)),
      title = "Official Certificate",
      author = null,
      creator = null,
      producer = null,
      fileSizeBytes = 120_000L,
      sha256 = "abc123",
      rendererVerified = true
    )
    val decision = OfficialDocumentProtection.evaluate(
      analysis = signedLetter,
      settings = QuickPdfSettings(paperSize = PaperSize.A4, orientation = PageOrientation.PORTRAIT, officialDocumentProtection = true)
    )
    assertTrue(decision.preserveOriginalBytes)
    assertNotNull(decision.reason)
    assertTrue(decision.reason!!.contains("signature", ignoreCase = true))
  }

  @Test
  fun `official document protection preserves encrypted and already-matching A4 PDFs`() {
    val encrypted = PdfAnalysis(
      isValidPdfHeader = true, hasEofMarker = true, isEncrypted = true,
      hasDigitalSignature = false, hasInteractiveForm = false, hasAnnotations = false, hasHyperlinks = false,
      pageCount = 1, pageGeometries = emptyList(), title = null, author = null, creator = null, producer = null,
      fileSizeBytes = 10_000L, sha256 = "enc", rendererVerified = false
    )
    assertTrue(OfficialDocumentProtection.evaluate(encrypted, QuickPdfSettings()).preserveOriginalBytes)

    val matchingA4 = encrypted.copy(
      isEncrypted = false,
      pageGeometries = listOf(PdfPageGeometry(0, 595.28f, 841.89f)),
      rendererVerified = true
    )
    val matchDecision = OfficialDocumentProtection.evaluate(matchingA4, QuickPdfSettings(paperSize = PaperSize.A4))
    assertTrue(matchDecision.preserveOriginalBytes)

    // Non-signed, non-encrypted A3 PDF CAN be transformed to A4
    val plainA3 = matchingA4.copy(pageGeometries = listOf(PdfPageGeometry(0, 841.89f, 1190.55f)))
    val transformDecision = OfficialDocumentProtection.evaluate(plainA3, QuickPdfSettings(paperSize = PaperSize.A4))
    assertFalse(transformDecision.preserveOriginalBytes)

    // Mode 4 Original Document always preserves even A3
    val mode4Decision = OfficialDocumentProtection.evaluate(
      plainA3,
      QuickPdfSettings(operationMode = OperationMode.ORIGINAL_DOCUMENT, paperSize = PaperSize.A4)
    )
    assertTrue(mode4Decision.preserveOriginalBytes)
  }

  @Test
  fun `pdf transformation geometry preserves exact aspect ratio and detects actual-size overflow`() {
    val srcW = 841.89f // A3 width
    val srcH = 1190.55f // A3 height
    val (fitRect, fitClips) = PdfTransformationEngine.computeAspectPreservingGeometry(
      sourceWidthPt = srcW,
      sourceHeightPt = srcH,
      targetWidthPt = PaperSize.A4.widthPt,
      targetHeightPt = PaperSize.A4.heightPt,
      marginPt = 28.35f,
      scalingMode = ScalingMode.FIT_TO_PAGE,
      customScalePercent = 100,
      centerH = true,
      centerV = true,
    )
    assertFalse(fitClips)
    val srcRatio = srcW / srcH
    val destRatio = fitRect.width() / fitRect.height()
    assertTrue("Aspect ratio must be preserved", abs(srcRatio - destRatio) < 0.001f)

    // Actual size A3 on A4 MUST report clipping warning
    val (_, actualClips) = PdfTransformationEngine.computeAspectPreservingGeometry(
      sourceWidthPt = srcW,
      sourceHeightPt = srcH,
      targetWidthPt = PaperSize.A4.widthPt,
      targetHeightPt = PaperSize.A4.heightPt,
      marginPt = 0f,
      scalingMode = ScalingMode.ACTUAL_SIZE,
      customScalePercent = 100,
      centerH = true,
      centerV = true,
    )
    assertTrue(actualClips)
  }

  @Test
  fun `page range parser parses complex ranges safely`() {
    assertEquals(listOf(0, 1, 2, 4, 6, 7), PdfTransformationEngine.parsePageRange("1-3, 5, 7-8", 10))
    assertEquals(listOf(0, 1, 2), PdfTransformationEngine.parsePageRange("", 3))
    assertEquals(listOf(1, 2, 3), PdfTransformationEngine.parsePageRange("4-2", 5))
  }

  @Test
  fun `custom paper dimensions convert accurately from mm, cm, and inches`() {
    val settingsMm = QuickPdfSettings(
      paperSize = PaperSize.CUSTOM,
      customWidth = 210f,
      customHeight = 297f,
      customDimensionUnit = DimensionUnit.MILLIMETERS,
      orientation = PageOrientation.PORTRAIT,
    )
    val (wMm, hMm) = settingsMm.resolvedTargetPageSizePt()
    assertTrue(abs(wMm - 595.28f) < 0.5f)
    assertTrue(abs(hMm - 841.89f) < 0.5f)

    val settingsIn = QuickPdfSettings(
      paperSize = PaperSize.CUSTOM,
      customWidth = 8.5f,
      customHeight = 11f,
      customDimensionUnit = DimensionUnit.INCHES,
      orientation = PageOrientation.LANDSCAPE,
    )
    val (wIn, hIn) = settingsIn.resolvedTargetPageSizePt()
    assertEquals(792f, wIn, 0.5f)
    assertEquals(612f, hIn, 0.5f)
  }

  @Test
  fun `html sanitizer strips script, iframe, inline handlers, and javascript URIs`() {
    val unsafe = """
      <html><body>
        <script>alert('xss')</script>
        <iframe src="https://evil.example"></iframe>
        <a href="javascript:steal()" onclick="hack()">Receipt</a>
        <p>Application Confirmed</p>
      </body></html>
    """.trimIndent()
    val clean = HtmlConversionEngine.sanitizeHtml(unsafe)
    assertFalse(clean.contains("<script", ignoreCase = true))
    assertFalse(clean.contains("<iframe", ignoreCase = true))
    assertFalse(clean.contains("onclick=", ignoreCase = true))
    assertFalse(clean.contains("javascript:", ignoreCase = true))
    assertTrue(clean.contains("Application Confirmed"))
  }

  @Test
  fun `color mode check prevents silent bypass of grayscale transformation`() {
    val a4 = PdfAnalysis(
      isValidPdfHeader = true, hasEofMarker = true, isEncrypted = false,
      hasDigitalSignature = false, hasInteractiveForm = false, hasAnnotations = false, hasHyperlinks = false,
      pageCount = 1, pageGeometries = listOf(PdfPageGeometry(0, 595.28f, 841.89f)),
      title = null, author = null, creator = null, producer = null,
      fileSizeBytes = 12_000L, sha256 = "abc", rendererVerified = true
    )
    val decision = OfficialDocumentProtection.evaluate(
      a4,
      QuickPdfSettings(paperSize = PaperSize.A4, colorMode = ColorMode.GRAYSCALE, officialDocumentProtection = true)
    )
    assertFalse(decision.preserveOriginalBytes)
  }

  @Test
  fun `synthetic PDF fixture validation verifies valid, signed, encrypted, truncated, and fake-HTML files`() {
    val tempDir = java.nio.file.Files.createTempDirectory("quickpdf_test_").toFile()
    try {
      // 1. Valid minimal A4 PDF
      val validPdf = java.io.File(tempDir, "valid_a4.pdf").apply {
        writeText(
          "%PDF-1.7\n" +
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
            "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
            "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595.28 841.89] >> endobj\n" +
            "4 0 obj << /Title (Admit Card 2026) /Author (Portal) >> endobj\n" +
            "%%EOF\n"
        )
      }
      val expectedHash = com.example.engine.PdfMetadataReader.computeSha256(validPdf)
      val validOutcome = com.example.engine.PdfValidationEngine.validatePdfFile(validPdf, expectedSourceSha256 = expectedHash)
      assertTrue("Valid PDF must pass validation", validOutcome.isValid)
      assertEquals(1, validOutcome.analysis.pageCount)
      assertEquals("Admit Card 2026", validOutcome.analysis.title)
      assertEquals(true, validOutcome.hashMatched)

      // 2. SHA-256 mismatch MUST fail validation
      val mismatchOutcome = com.example.engine.PdfValidationEngine.validatePdfFile(validPdf, expectedSourceSha256 = "0000deadbeef")
      assertFalse(mismatchOutcome.isValid)
      assertEquals(false, mismatchOutcome.hashMatched)

      // 3. Digitally signed Letter PDF detected & preserved byte-for-byte
      val signedPdf = java.io.File(tempDir, "signed_letter.pdf").apply {
        writeText(
          "%PDF-1.7\n" +
            "1 0 obj << /Type /Catalog /Pages 2 0 R /AcroForm << /SigFlags 3 >> >> endobj\n" +
            "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
            "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >> endobj\n" +
            "4 0 obj << /Type /Sig /SubFilter /adbe.pkcs7.detached /ByteRange [0 100 200 300] >> endobj\n" +
            "%%EOF\n"
        )
      }
      val signedOutcome = com.example.engine.PdfValidationEngine.validatePdfFile(signedPdf)
      assertTrue(signedOutcome.isValid)
      assertTrue(signedOutcome.analysis.hasDigitalSignature)
      assertTrue(signedOutcome.analysis.hasInteractiveForm)
      val protection = OfficialDocumentProtection.evaluate(signedOutcome.analysis, QuickPdfSettings(paperSize = PaperSize.A4))
      assertTrue(protection.preserveOriginalBytes)

      // 4. Encrypted PDF distinguished from corrupted PDF
      val encryptedPdf = java.io.File(tempDir, "encrypted.pdf").apply {
        writeText(
          "%PDF-1.7\n" +
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
            "2 0 obj << /Type /Pages /Count 2 >> endobj\n" +
            "3 0 obj << /Encrypt << /Filter /Standard /V 2 >> >> endobj\n" +
            "%%EOF\n"
        )
      }
      val encOutcome = com.example.engine.PdfValidationEngine.validatePdfFile(encryptedPdf)
      assertTrue(encOutcome.isValid)
      assertTrue(encOutcome.analysis.isEncrypted)

      // 5. Truncated PDF (missing %%EOF) MUST fail
      val truncatedPdf = java.io.File(tempDir, "truncated.pdf").apply {
        writeText("%PDF-1.7\n1 0 obj << /Type /Catalog >> endobj\n")
      }
      val truncOutcome = com.example.engine.PdfValidationEngine.validatePdfFile(truncatedPdf)
      assertFalse(truncOutcome.isValid)
      assertTrue(truncOutcome.errorMessage.orEmpty().contains("EOF", ignoreCase = true))

      // 6. Fake HTML masquerading as .pdf MUST fail
      val fakePdf = java.io.File(tempDir, "fake_login.pdf").apply {
        writeText("<!DOCTYPE html><html><body><form><input type=\"password\"></form></body></html>")
      }
      val fakeOutcome = com.example.engine.PdfValidationEngine.validatePdfFile(fakePdf)
      assertFalse(fakeOutcome.isValid)

      // 7. Zero-byte file MUST fail
      val emptyPdf = java.io.File(tempDir, "empty.pdf").apply { createNewFile() }
      val emptyOutcome = com.example.engine.PdfValidationEngine.validatePdfFile(emptyPdf)
      assertFalse(emptyOutcome.isValid)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `secure download handler blocks loopback, link-local, RFC1918, CGNAT, and unique-local IPv6 hosts`() {
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("localhost"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("portal.local"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("service.internal"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("127.0.0.1"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("10.0.0.1"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("172.16.0.1"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("192.168.1.1"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("169.254.169.254"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("100.64.0.1"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("::1"))
    assertTrue(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("fc00::1"))
    assertFalse(com.example.engine.SecureDownloadHandler.isPrivateOrBlockedHost("93.184.216.34"))
  }

  @Test
  fun `custom margins and all standard paper sizes resolve to expected PDF point dimensions`() {
    assertEquals(595.28f, PaperSize.A4.widthPt, 0.01f)
    assertEquals(841.89f, PaperSize.A4.heightPt, 0.01f)
    assertEquals(612f, PaperSize.LETTER.widthPt, 0.01f)
    assertEquals(792f, PaperSize.LETTER.heightPt, 0.01f)
    assertEquals(612f, PaperSize.LEGAL.widthPt, 0.01f)
    assertEquals(1008f, PaperSize.LEGAL.heightPt, 0.01f)
    assertEquals(841.89f, PaperSize.A3.widthPt, 0.01f)
    assertEquals(1190.55f, PaperSize.A3.heightPt, 0.01f)
    assertEquals(419.53f, PaperSize.A5.widthPt, 0.01f)
    assertEquals(595.28f, PaperSize.A5.heightPt, 0.01f)
  }
}
