package com.example

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.DownloadHistoryEntity
import com.example.data.HistoryDatabase
import com.example.data.HistoryRepository
import com.example.data.SettingsRepository
import com.example.engine.AcquisitionResult
import com.example.engine.DocumentAcquisitionEngine
import com.example.engine.DownloadOutcome
import com.example.engine.HtmlConversionEngine
import com.example.engine.OfficialDocumentProtection
import com.example.engine.PdfMetadataReader
import com.example.engine.PdfValidationEngine
import com.example.engine.SecureDownloadHandler
import com.example.engine.ShareIntentParser
import com.example.engine.TemporaryFileManager
import com.example.model.FailureCategory
import com.example.model.OperationMode
import com.example.model.PaperSize
import com.example.model.QuickPdfSettings
import com.example.print.QuickPdfPrintService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuickPdfRobolectricTest {

  private fun context(): Context = ApplicationProvider.getApplicationContext()

  private fun syntheticMinimalPdfBytes(
    widthPt: Int = 595,
    heightPt: Int = 842,
    extraDictEntries: String = "",
    title: String = "Synthetic Examination Application",
  ): ByteArray {
    val pdf = buildString {
      append("%PDF-1.4\n")
      append("1 0 obj << /Type /Catalog /Pages 2 0 R $extraDictEntries >> endobj\n")
      append("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n")
      append("3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 $widthPt $heightPt] >> endobj\n")
      append("4 0 obj << /Title ($title) /Author (QuickPDF Test) >> endobj\n")
      append("trailer << /Root 1 0 R /Info 4 0 R >>\n")
      append("%%EOF\n")
    }
    return pdf.toByteArray(Charsets.ISO_8859_1)
  }

  @Test
  fun `manifest registers real Sharesheet targets and QuickPdfPrintService`() {
    val ctx = context()
    val pm = ctx.packageManager

    // Verify ACTION_SEND PDF intent filter
    val sendPdf = Intent(Intent.ACTION_SEND).setType("application/pdf")
    val resolvedSend = pm.queryIntentActivities(sendPdf, PackageManager.MATCH_DEFAULT_ONLY)
    assertTrue(
      "MainActivity must resolve ACTION_SEND application/pdf",
      resolvedSend.any { it.activityInfo.name.endsWith("MainActivity") }
    )

    // Verify ACTION_SEND text/plain intent filter (Chrome URL sharing)
    val sendText = Intent(Intent.ACTION_SEND).setType("text/plain")
    val resolvedText = pm.queryIntentActivities(sendText, PackageManager.MATCH_DEFAULT_ONLY)
    assertTrue(
      "MainActivity must resolve ACTION_SEND text/plain",
      resolvedText.any { it.activityInfo.name.endsWith("MainActivity") }
    )

    // Verify QuickPdfPrintService declaration and BIND_PRINT_SERVICE permission
    val serviceInfo = pm.getServiceInfo(
      ComponentName(ctx, QuickPdfPrintService::class.java),
      PackageManager.GET_META_DATA
    )
    assertEquals("android.permission.BIND_PRINT_SERVICE", serviceInfo.permission)
    assertTrue(serviceInfo.exported)
  }

  @Test
  fun `synthetic signed, encrypted, and corrupted PDF fixtures are classified accurately`() {
    val tempManager = TemporaryFileManager(context())
    val opDir = tempManager.createOperationDir("fixture_test")
    try {
      // 1. Digitally signed Letter PDF
      val signedFile = tempManager.createTempFile(opDir, "signed", ".pdf")
      signedFile.writeBytes(
        syntheticMinimalPdfBytes(
          widthPt = 612,
          heightPt = 792,
          extraDictEntries = "/AcroForm << /SigFlags 3 >> /Type /Sig /ByteRange [0 100 200 300]"
        )
      )
      val signedAnalysis = PdfMetadataReader.analyze(signedFile)
      assertTrue(signedAnalysis.isValidPdfHeader)
      assertTrue(signedAnalysis.hasEofMarker)
      assertTrue(signedAnalysis.hasDigitalSignature)
      assertEquals("Synthetic Examination Application", signedAnalysis.title)
      assertTrue(
        OfficialDocumentProtection.evaluate(signedAnalysis, QuickPdfSettings()).preserveOriginalBytes
      )

      // 2. Encrypted PDF distinguished from corruption
      val encFile = tempManager.createTempFile(opDir, "encrypted", ".pdf")
      encFile.writeBytes(syntheticMinimalPdfBytes(extraDictEntries = "/Encrypt 5 0 R"))
      val encValidation = PdfValidationEngine.validatePdfFile(encFile)
      assertTrue("Encrypted PDF must not be falsely rejected as corrupt", encValidation.isValid)
      assertTrue(encValidation.analysis.isEncrypted)

      // 3. Truncated / corrupted PDF rejected cleanly
      val corruptFile = tempManager.createTempFile(opDir, "corrupt", ".pdf")
      corruptFile.writeBytes("%PDF-1.4\n1 0 obj truncated without eof".toByteArray())
      val corruptValidation = PdfValidationEngine.validatePdfFile(corruptFile)
      assertFalse(corruptValidation.isValid)

      // 4. HTML error masquerading as .pdf rejected cleanly
      val htmlAsPdf = tempManager.createTempFile(opDir, "fake", ".pdf")
      htmlAsPdf.writeText("<html><head><title>403 Forbidden</title></head><body>Access Denied</body></html>")
      val fakeValidation = PdfValidationEngine.validatePdfFile(htmlAsPdf)
      assertFalse(fakeValidation.isValid)
    } finally {
      tempManager.deleteOperationDir(opDir)
    }
  }

  @Test
  fun `share intent parser detects Chrome blob URLs, blocks file URIs, and decodes data PDFs`() = runTest {
    val ctx = context()
    val tempManager = TemporaryFileManager(ctx)
    val downloader = SecureDownloadHandler(ctx)
    val engine = DocumentAcquisitionEngine(downloader, tempManager)

    // 1. Chrome blob: URL -> honest CHROME_BLOB_OR_SESSION failure with Virtual Printer & Browser options
    val blobDir = tempManager.createOperationDir("blob_test")
    try {
      val blobIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "blob:https://portal.gov.example/a1b2c3d4-5678-90ab")
      }
      val parsed = ShareIntentParser.parseAndStage(ctx, blobIntent, blobDir, tempManager)
      assertTrue(parsed.hasExternalBlobUrl)
      val acquired = engine.acquireFromPayload(parsed, QuickPdfSettings())
      assertTrue(acquired is AcquisitionResult.Failed)
      val failure = (acquired as AcquisitionResult.Failed).failure
      assertEquals(FailureCategory.CHROME_BLOB_OR_SESSION, failure.category)
      assertTrue(failure.canOfferVirtualPrinter)
      assertTrue(failure.canOfferDocumentBrowser)
    } finally {
      tempManager.deleteOperationDir(blobDir)
    }

    // 2. file:// URI blocked for security
    val fileUriDir = tempManager.createOperationDir("file_uri_test")
    try {
      val evilIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///etc/hosts"))
      }
      val parsed = ShareIntentParser.parseAndStage(ctx, evilIntent, fileUriDir, tempManager)
      assertTrue(parsed.stagedStreams.isEmpty())
      assertNotNull(parsed.streamReadError)
    } finally {
      tempManager.deleteOperationDir(fileUriDir)
    }

    // 3. Valid base64 data:application/pdf URL decoded and acquired directly
    val dataDir = tempManager.createOperationDir("data_pdf_test")
    try {
      val b64 = Base64.encodeToString(syntheticMinimalPdfBytes(), Base64.NO_WRAP)
      val dataIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "data:application/pdf;base64,$b64")
      }
      val parsed = ShareIntentParser.parseAndStage(ctx, dataIntent, dataDir, tempManager)
      val acquired = engine.acquireFromPayload(parsed, QuickPdfSettings())
      assertTrue("data: PDF should acquire cleanly", acquired is AcquisitionResult.ReadyPdf)
      val ready = acquired as AcquisitionResult.ReadyPdf
      val validation = PdfValidationEngine.validatePdfFile(ready.stagedPdfFile)
      assertTrue(validation.isValid)
    } finally {
      tempManager.deleteOperationDir(dataDir)
    }

    // 4. Ambiguous plain text is NOT silently saved as PDF unless explicitly confirmed
    val textDir = tempManager.createOperationDir("plain_text_test")
    try {
      val textIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "Examination Roll Note: Bring two passport photos.")
      }
      val parsed = ShareIntentParser.parseAndStage(ctx, textIntent, textDir, tempManager)
      val denied = engine.acquireFromPayload(parsed, QuickPdfSettings(), allowPlainTextConversion = false)
      assertTrue(denied is AcquisitionResult.Failed)
      assertTrue((denied as AcquisitionResult.Failed).failure.canOfferTextToPdf)
    } finally {
      tempManager.deleteOperationDir(textDir)
    }
  }

  @Test
  fun `secure download handler blocks HTTP, private IPs, and localhost SSRF`() = runTest {
    val ctx = context()
    val handler = SecureDownloadHandler(ctx)
    val tempManager = TemporaryFileManager(ctx)
    val opDir = tempManager.createOperationDir("sec_net")
    try {
      val out = tempManager.createTempFile(opDir, "net", ".bin")
      val httpResult = handler.downloadToFile("http://example.com/form.pdf", out)
      assertTrue(httpResult is DownloadOutcome.Failure)
      assertEquals(FailureCategory.TLS_SECURITY_ERROR, (httpResult as DownloadOutcome.Failure).failure.category)

      assertTrue(handler.isPrivateOrBlockedHost("localhost"))
      assertTrue(handler.isPrivateOrBlockedHost("127.0.0.1"))
      assertTrue(handler.isPrivateOrBlockedHost("192.168.1.10"))
      assertTrue(handler.isPrivateOrBlockedHost("10.0.0.5"))
      assertTrue(handler.isPrivateOrBlockedHost("169.254.169.254"))
    } finally {
      tempManager.deleteOperationDir(opDir)
    }
  }

  @Test
  fun `html conversion produces valid multi-language Unicode PDF with English, Hindi, and Gujarati`() {
    val tempManager = TemporaryFileManager(context())
    val opDir = tempManager.createOperationDir("unicode_html")
    try {
      val outFile = tempManager.createTempFile(opDir, "unicode", ".pdf")
      val html = """
        <html>
          <head><title>Synthetic Examination Confirmation</title></head>
          <body>
            <h1>Examination Application Confirmation</h1>
            <p>Applicant: Demo Candidate (Synthetic Test Fixture)</p>
            <p>Hindi: परीक्षा आवेदन पुष्टि पत्र</p>
            <p>Gujarati: પરીક્ષા અરજી પુષ્ટિ પત્ર</p>
          </body>
        </html>
      """.trimIndent()
      val pages = HtmlConversionEngine.convertHtmlToPdf(
        rawHtml = html,
        documentTitle = "Synthetic Examination Confirmation",
        sourceLabel = "portal.example",
        outputFile = outFile,
        settings = QuickPdfSettings()
      )
      assertTrue(pages >= 1)
      assertTrue(outFile.exists() && outFile.length() > 200L)
    } finally {
      tempManager.deleteOperationDir(opDir)
    }
  }

  @Test
  fun `settings repository persists changes and round-trips non-sensitive JSON`() = runTest {
    val repo = SettingsRepository(context())
    repo.updateSettings {
      it.copy(
        operationMode = OperationMode.QUICK_SETTINGS,
        paperSize = PaperSize.LETTER,
        officialDocumentProtection = true,
        customDirectoryUri = "content://secret.tree/should-not-export"
      )
    }
    val json = repo.exportNonSensitiveSettingsJson()
    assertFalse("Sensitive customDirectoryUri must never be exported", json.contains("secret.tree"))
    assertTrue(json.contains("QUICK_SETTINGS"))

    repo.resetToDefaults()
    assertEquals(OperationMode.INSTANT_SAVE, repo.getCurrentSettings().operationMode)

    val importResult = repo.importNonSensitiveSettingsJson(json)
    assertTrue(importResult.isSuccess)
    assertEquals(OperationMode.QUICK_SETTINGS, repo.getCurrentSettings().operationMode)
    assertEquals(PaperSize.LETTER, repo.getCurrentSettings().paperSize)
  }

  @Test
  fun `room history repository stores, queries, detects SHA-256 duplicates, renames, and removes`() = runTest {
    val db = Room.inMemoryDatabaseBuilder(context(), HistoryDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = HistoryRepository(context(), db.downloadHistoryDao())
      val id = repo.recordDownload(
        DownloadHistoryEntity(
          displayName = "Admit_Card.pdf",
          contentUri = "content://downloads/101",
          destinationLabel = "Downloads",
          pageCount = 2,
          fileSizeBytes = 245_000L,
          sha256 = "deadbeef1234",
          acquisitionMethod = "Direct PDF Stream",
          preservedOriginalBytes = true,
          protectionNote = "Digital signature preserved",
          paperSizeSummary = "A4 Portrait",
          fileAvailable = true,
        )
      )
      assertTrue(id > 0L)
      val list = repo.allHistory.first()
      assertEquals(1, list.size)
      assertEquals("Admit_Card.pdf", list.first().displayName)

      val dup = repo.findBySha256("deadbeef1234")
      assertNotNull(dup)

      repo.updateNameAndUri(id, "Admit_Card_Final.pdf", "content://downloads/101")
      assertEquals("Admit_Card_Final.pdf", repo.getById(id)?.displayName)

      repo.removeFromHistory(id)
      assertTrue(repo.allHistory.first().isEmpty())
    } finally {
      db.close()
    }
  }
}
