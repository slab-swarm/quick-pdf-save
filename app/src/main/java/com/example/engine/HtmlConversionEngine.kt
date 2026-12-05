package com.example.engine

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.webkit.WebView
import androidx.core.text.HtmlCompat
import com.example.model.PageOrientation
import com.example.model.PaperSize
import com.example.model.QuickPdfSettings
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Converts sanitized HTML, plain text, or live rendered WebView content into multi-page PDF documents.
 * Uses Android's native Skia PdfDocument canvas to produce searchable, selectable Unicode text
 * (supporting English, Hindi Devanagari, Gujarati, and full Unicode) without any hidden APIs.
 */
object HtmlConversionEngine {

  private const val MAX_PAGES = 150
  private const val MAX_HTML_CHARS = 500_000

  private val scriptTagRegex = Regex("<script\\b[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val styleTagRegex = Regex("<style\\b[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val iframeTagRegex = Regex("<(iframe|object|embed|applet)\\b[^>]*>.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
  private val selfClosingUnsafeRegex = Regex("<(iframe|object|embed|script|link|meta)\\b[^>]*/?>", RegexOption.IGNORE_CASE)
  private val eventHandlerRegex = Regex("\\son[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", RegexOption.IGNORE_CASE)
  private val jsUriRegex = Regex("javascript\\s*:", RegexOption.IGNORE_CASE)

  /**
   * Sanitizes untrusted HTML by removing executable scripts, iframes, embeds, event handlers, and javascript: URIs.
   */
  fun sanitizeHtml(rawHtml: String): String {
    val bounded = rawHtml.take(MAX_HTML_CHARS)
    return bounded
      .replace(scriptTagRegex, "")
      .replace(styleTagRegex, "")
      .replace(iframeTagRegex, "")
      .replace(selfClosingUnsafeRegex, "")
      .replace(eventHandlerRegex, "")
      .replace(jsUriRegex, "blocked:")
  }

  /**
   * Converts sanitized HTML into a multi-page selectable-text PDF using native StaticLayout + PdfDocument.
   */
  fun convertHtmlToPdf(
    rawHtml: String,
    documentTitle: String?,
    sourceLabel: String?,
    outputFile: File,
    settings: QuickPdfSettings,
  ): Int {
    val sanitized = sanitizeHtml(rawHtml)
    val spanned = HtmlCompat.fromHtml(sanitized, HtmlCompat.FROM_HTML_MODE_LEGACY)
    val plainContent = spanned.toString().replace(Regex("\\n{3,}"), "\n\n").trim()
    require(plainContent.isNotBlank()) { "HTML document contained no readable text content." }
    return convertFormattedTextToPdf(
      title = documentTitle ?: DocumentTypeDetector.extractHtmlTitle(rawHtml),
      subtitle = sourceLabel,
      bodyText = plainContent,
      outputFile = outputFile,
      settings = settings,
    )
  }

  /**
   * Converts explicit user-requested plain text into a clean multi-page selectable-text PDF.
   */
  fun convertFormattedTextToPdf(
    title: String?,
    subtitle: String?,
    bodyText: String,
    outputFile: File,
    settings: QuickPdfSettings,
  ): Int {
    val boundedText = bodyText.take(MAX_HTML_CHARS).trim()
    require(boundedText.isNotBlank()) { "Text content is empty." }

    val (pageW, pageH) = resolveTargetPageSize(settings)
    val margin = settings.resolvedMarginPt().coerceIn(20f, minOf(pageW, pageH) * 0.2f)
    val contentWidth = (pageW - 2f * margin).roundToInt().coerceAtLeast(100)
    val contentTop = margin
    val footerHeight = 18f
    val contentBottom = pageH - margin - footerHeight

    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.BLACK
      textSize = 15f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.DKGRAY
      textSize = 9.5f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.BLACK
      textSize = 11f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.GRAY
      textSize = 8.5f
      textAlign = Paint.Align.RIGHT
    }

    val bodyLayout = StaticLayout.Builder
      .obtain(boundedText, 0, boundedText.length, bodyPaint, contentWidth)
      .setAlignment(Layout.Alignment.ALIGN_NORMAL)
      .setLineSpacing(3.5f, 1.15f)
      .setIncludePad(false)
      .build()

    val doc = PdfDocument()
    var pageNumber = 0
    try {
      var currentLine = 0
      val totalLines = bodyLayout.lineCount

      while (currentLine < totalLines && pageNumber < MAX_PAGES) {
        pageNumber++
        val pageInfo = PdfDocument.PageInfo.Builder(
          pageW.roundToInt(),
          pageH.roundToInt(),
          pageNumber
        ).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        var cursorY = contentTop

        // Header on first page
        if (pageNumber == 1 && !title.isNullOrBlank()) {
          val titleLayout = StaticLayout.Builder
            .obtain(title.take(180), 0, minOf(title.length, 180), titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
          canvas.save()
          canvas.translate(margin, cursorY)
          titleLayout.draw(canvas)
          canvas.restore()
          cursorY += titleLayout.height + 6f

          if (!subtitle.isNullOrBlank()) {
            val subLayout = StaticLayout.Builder
              .obtain(subtitle.take(180), 0, minOf(subtitle.length, 180), subtitlePaint, contentWidth)
              .setAlignment(Layout.Alignment.ALIGN_NORMAL)
              .build()
            canvas.save()
            canvas.translate(margin, cursorY)
            subLayout.draw(canvas)
            canvas.restore()
            cursorY += subLayout.height + 8f
          }

          val dividerPaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 0.75f
          }
          canvas.drawLine(margin, cursorY, pageW - margin, cursorY, dividerPaint)
          cursorY += 10f
        }

        val availableHeight = (contentBottom - cursorY).coerceAtLeast(40f)
        val startTop = bodyLayout.getLineTop(currentLine)
        var endLine = currentLine
        while (endLine < totalLines) {
          val lineBottom = bodyLayout.getLineBottom(endLine)
          if (lineBottom - startTop > availableHeight && endLine > currentLine) {
            break
          }
          endLine++
        }

        // Clip and draw only the lines belonging to this page cleanly (prevents split text lines!)
        val sliceHeight = (bodyLayout.getLineBottom(endLine - 1) - startTop).toFloat()
        canvas.save()
        canvas.translate(margin, cursorY)
        canvas.clipRect(0f, 0f, contentWidth.toFloat(), sliceHeight)
        canvas.translate(0f, -startTop.toFloat())
        bodyLayout.draw(canvas)
        canvas.restore()

        canvas.drawText(
          "Page $pageNumber",
          pageW - margin,
          pageH - margin + 6f,
          footerPaint
        )

        doc.finishPage(page)
        currentLine = endLine
      }

      FileOutputStream(outputFile).use { fos ->
        doc.writeTo(fos)
        fos.flush()
      }
    } finally {
      doc.close()
    }

    return pageNumber
  }

  /**
   * Captures a live rendered Android WebView (already loaded in QuickPDF's Document Browser)
   * directly into a multi-page vector/canvas PdfDocument at exact target paper dimensions.
   * Must be called on the Main thread.
   */
  fun captureLiveWebViewToPdf(
    webView: WebView,
    outputFile: File,
    settings: QuickPdfSettings,
  ): Int {
    val viewWidth = webView.width.coerceAtLeast(1)
    @Suppress("DEPRECATION")
    val contentHeightPx = (webView.contentHeight * webView.scale).roundToInt().coerceAtLeast(webView.height)
    require(viewWidth > 0 && contentHeightPx > 0) { "WebView has not finished rendering content." }

    val (pageW, pageH) = resolveTargetPageSize(settings)
    val margin = settings.resolvedMarginPt().coerceIn(0f, minOf(pageW, pageH) * 0.2f)
    val drawW = (pageW - 2f * margin).coerceAtLeast(72f)
    val drawH = (pageH - 2f * margin).coerceAtLeast(72f)

    // Map WebView CSS width onto target printable width preserving exact aspect ratio
    val scale = drawW / viewWidth.toFloat()
    val pageSliceHeightPx = (drawH / scale).coerceAtLeast(1f)
    val totalPages = ceil(contentHeightPx.toFloat() / pageSliceHeightPx).toInt().coerceIn(1, MAX_PAGES)

    val doc = PdfDocument()
    try {
      for (pageIdx in 0 until totalPages) {
        val pageInfo = PdfDocument.PageInfo.Builder(
          pageW.roundToInt(),
          pageH.roundToInt(),
          pageIdx + 1
        ).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        canvas.save()
        canvas.translate(margin, margin)
        canvas.clipRect(0f, 0f, drawW, drawH)
        canvas.scale(scale, scale)
        canvas.translate(0f, -(pageIdx * pageSliceHeightPx))
        webView.draw(canvas)
        canvas.restore()

        doc.finishPage(page)
      }
      FileOutputStream(outputFile).use { fos ->
        doc.writeTo(fos)
        fos.flush()
      }
    } finally {
      doc.close()
    }
    return totalPages
  }

  private fun resolveTargetPageSize(settings: QuickPdfSettings): Pair<Float, Float> {
    if (settings.paperSize == PaperSize.ORIGINAL) {
      return when (settings.orientation) {
        PageOrientation.LANDSCAPE -> PaperSize.A4.heightPt to PaperSize.A4.widthPt
        else -> PaperSize.A4.widthPt to PaperSize.A4.heightPt
      }
    }
    return settings.resolvedTargetPageSizePt()
  }
}
