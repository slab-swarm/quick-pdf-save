package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.model.ColorMode
import com.example.model.PageOrientation
import com.example.model.PaperSize
import com.example.model.QuickPdfSettings
import com.example.model.ScalingMode
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.min
import kotlin.math.roundToInt

data class TransformResult(
  val outputFile: File,
  val pageCount: Int,
  val clippingWarning: String? = null,
)

/**
 * Transforms non-protected PDFs to requested paper dimensions, orientation, scaling, margins,
 * page range, rotation, and color mode while strictly preserving aspect ratio and bounded RAM.
 */
object PdfTransformationEngine {

  private const val MAX_RENDER_DIMENSION_PX = 3600 // Prevents OOM on high-DPI large paper sizes

  /**
   * Parses user page ranges like "1-3, 5, 7-9" into sorted 0-based page indices.
   * Empty or blank spec selects all pages.
   */
  fun parsePageRange(spec: String, totalPages: Int): List<Int> {
    if (totalPages <= 0) return emptyList()
    val trimmed = spec.trim()
    if (trimmed.isBlank()) return (0 until totalPages).toList()

    val selected = linkedSetOf<Int>()
    for (part in trimmed.split(",")) {
      val token = part.trim()
      if (token.isEmpty()) continue
      if (token.contains("-")) {
        val bounds = token.split("-")
        if (bounds.size == 2) {
          val start = bounds[0].trim().toIntOrNull() ?: continue
          val end = bounds[1].trim().toIntOrNull() ?: continue
          val lo = minOf(start, end).coerceIn(1, totalPages)
          val hi = maxOf(start, end).coerceIn(1, totalPages)
          for (p in lo..hi) selected += (p - 1)
        }
      } else {
        val page = token.toIntOrNull() ?: continue
        if (page in 1..totalPages) selected += (page - 1)
      }
    }
    return if (selected.isEmpty()) (0 until totalPages).toList() else selected.toList()
  }

  data class PageRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
  ) {
    fun width(): Float = right - left
    fun height(): Float = bottom - top
    fun toAndroidRectF(): RectF = RectF(left, top, right, bottom)
  }

  /**
   * Pure-Kotlin aspect-ratio-preserving destination rectangle calculation.
   * Never stretches text, photos, signatures, QR codes, barcodes, or stamps.
   */
  fun computeAspectPreservingGeometry(
    sourceWidthPt: Float,
    sourceHeightPt: Float,
    targetWidthPt: Float,
    targetHeightPt: Float,
    marginPt: Float,
    scalingMode: ScalingMode,
    customScalePercent: Int,
    centerH: Boolean,
    centerV: Boolean,
  ): Pair<PageRect, Boolean> {
    val safeMargin = marginPt.coerceAtMost(min(targetWidthPt, targetHeightPt) * 0.25f)
    val availW = (targetWidthPt - 2f * safeMargin).coerceAtLeast(16f)
    val availH = (targetHeightPt - 2f * safeMargin).coerceAtLeast(16f)
    val srcW = sourceWidthPt.coerceAtLeast(1f)
    val srcH = sourceHeightPt.coerceAtLeast(1f)

    val fitScale = min(availW / srcW, availH / srcH)
    val scale = when (scalingMode) {
      ScalingMode.FIT_TO_PAGE -> fitScale
      ScalingMode.SHRINK_OVERSIZED_ONLY -> min(1f, fitScale)
      ScalingMode.ACTUAL_SIZE -> 1f
      ScalingMode.CUSTOM_PERCENTAGE -> (customScalePercent.coerceIn(25, 200) / 100f)
    }

    val drawW = srcW * scale
    val drawH = srcH * scale
    val wouldClip = drawW > targetWidthPt + 1f || drawH > targetHeightPt + 1f

    val left = if (centerH) {
      (targetWidthPt - drawW) / 2f
    } else {
      safeMargin
    }
    val top = if (centerV) {
      (targetHeightPt - drawH) / 2f
    } else {
      safeMargin
    }
    return PageRect(left, top, left + drawW, top + drawH) to wouldClip
  }

  /**
   * Computes exact destination draw rectangle inside target page while strictly preserving aspect ratio.
   */
  fun computeAspectPreservingRect(
    sourceWidthPt: Float,
    sourceHeightPt: Float,
    targetWidthPt: Float,
    targetHeightPt: Float,
    marginPt: Float,
    scalingMode: ScalingMode,
    customScalePercent: Int,
    centerH: Boolean,
    centerV: Boolean,
  ): Pair<RectF, Boolean> {
    val (rect, clips) = computeAspectPreservingGeometry(
      sourceWidthPt, sourceHeightPt, targetWidthPt, targetHeightPt,
      marginPt, scalingMode, customScalePercent, centerH, centerV
    )
    return rect.toAndroidRectF() to clips
  }

  suspend fun transformPdf(
    sourceFile: File,
    outputFile: File,
    settings: QuickPdfSettings,
    onPageProgress: (current: Int, total: Int) -> Unit = { _, _ -> },
  ): TransformResult {
    val paint = buildColorPaint(settings.colorMode)
    val marginPt = settings.resolvedMarginPt()
    val dpi = settings.resolvedDpi()
    val rotation = ((settings.pageRotationDegrees % 360) + 360) % 360
    var clippingDetected = false
    var writtenPages = 0

    val outDoc = PdfDocument()
    try {
      ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
          val pageIndices = parsePageRange(settings.pageRangeSpec, renderer.pageCount)
          require(pageIndices.isNotEmpty()) { "Selected page range contains no valid pages." }

          pageIndices.forEachIndexed { outIdx, srcIdx ->
            coroutineContext.ensureActive()
            onPageProgress(outIdx + 1, pageIndices.size)

            renderer.openPage(srcIdx).use { page ->
              val rawSrcW = page.width.toFloat().coerceAtLeast(1f)
              val rawSrcH = page.height.toFloat().coerceAtLeast(1f)
              val rotatedSrcW = if (rotation == 90 || rotation == 270) rawSrcH else rawSrcW
              val rotatedSrcH = if (rotation == 90 || rotation == 270) rawSrcW else rawSrcH

              val (targetW, targetH) = resolveOutputPageDimensions(
                srcW = rotatedSrcW,
                srcH = rotatedSrcH,
                settings = settings
              )

              val (destRect, clips) = computeAspectPreservingRect(
                sourceWidthPt = rotatedSrcW,
                sourceHeightPt = rotatedSrcH,
                targetWidthPt = targetW,
                targetHeightPt = targetH,
                marginPt = marginPt,
                scalingMode = settings.scalingMode,
                customScalePercent = settings.customScalePercent,
                centerH = settings.centerHorizontally,
                centerV = settings.centerVertically,
              )
              if (clips) clippingDetected = true

              // Render source page at safe bounded DPI and recycle immediately
              val dpiScale = dpi / 72f
              var bmpW = (rawSrcW * dpiScale).roundToInt().coerceAtLeast(1)
              var bmpH = (rawSrcH * dpiScale).roundToInt().coerceAtLeast(1)
              val maxDim = maxOf(bmpW, bmpH)
              if (maxDim > MAX_RENDER_DIMENSION_PX) {
                val clamp = MAX_RENDER_DIMENSION_PX.toFloat() / maxDim
                bmpW = (bmpW * clamp).roundToInt().coerceAtLeast(1)
                bmpH = (bmpH * clamp).roundToInt().coerceAtLeast(1)
              }

              val pageBitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
              try {
                pageBitmap.eraseColor(Color.WHITE)
                page.render(pageBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                val pageInfo = PdfDocument.PageInfo.Builder(
                  targetW.roundToInt().coerceAtLeast(72),
                  targetH.roundToInt().coerceAtLeast(72),
                  outIdx + 1
                ).create()
                val outPage = outDoc.startPage(pageInfo)
                val canvas: Canvas = outPage.canvas
                canvas.drawColor(Color.WHITE)

                if (rotation != 0) {
                  canvas.save()
                  canvas.rotate(rotation.toFloat(), destRect.centerX(), destRect.centerY())
                  val drawW = if (rotation == 90 || rotation == 270) destRect.height() else destRect.width()
                  val drawH = if (rotation == 90 || rotation == 270) destRect.width() else destRect.height()
                  val rotRect = RectF(
                    destRect.centerX() - drawW / 2f,
                    destRect.centerY() - drawH / 2f,
                    destRect.centerX() + drawW / 2f,
                    destRect.centerY() + drawH / 2f
                  )
                  canvas.drawBitmap(pageBitmap, null, rotRect, paint)
                  canvas.restore()
                } else {
                  canvas.drawBitmap(pageBitmap, null, destRect, paint)
                }

                outDoc.finishPage(outPage)
                writtenPages++
              } finally {
                pageBitmap.recycle()
              }
            }
          }
        }
      }

      FileOutputStream(outputFile).use { fos ->
        outDoc.writeTo(fos)
        fos.flush()
      }
    } finally {
      outDoc.close()
    }

    val warning = if (clippingDetected) {
      "Warning: Actual size / custom scale exceeded selected paper size; edges may be clipped. Switch to 'Fit to page' to prevent clipping."
    } else {
      null
    }
    return TransformResult(
      outputFile = outputFile,
      pageCount = writtenPages,
      clippingWarning = warning
    )
  }

  private fun resolveOutputPageDimensions(
    srcW: Float,
    srcH: Float,
    settings: QuickPdfSettings,
  ): Pair<Float, Float> {
    if (settings.paperSize == PaperSize.ORIGINAL) {
      return when (settings.orientation) {
        PageOrientation.PORTRAIT -> minOf(srcW, srcH) to maxOf(srcW, srcH)
        PageOrientation.LANDSCAPE -> maxOf(srcW, srcH) to minOf(srcW, srcH)
        PageOrientation.AUTOMATIC, PageOrientation.PRESERVE_ORIGINAL -> srcW to srcH
      }
    }
    val (baseW, baseH) = settings.resolvedTargetPageSizePt()
    return when (settings.orientation) {
      PageOrientation.PORTRAIT -> minOf(baseW, baseH) to maxOf(baseW, baseH)
      PageOrientation.LANDSCAPE -> maxOf(baseW, baseH) to minOf(baseW, baseH)
      PageOrientation.AUTOMATIC, PageOrientation.PRESERVE_ORIGINAL -> {
        if (srcW > srcH) maxOf(baseW, baseH) to minOf(baseW, baseH)
        else minOf(baseW, baseH) to maxOf(baseW, baseH)
      }
    }
  }

  fun buildColorPaint(colorMode: ColorMode): Paint {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    when (colorMode) {
      ColorMode.ORIGINAL -> Unit
      ColorMode.GRAYSCALE -> {
        val cm = ColorMatrix().apply { setSaturation(0f) }
        paint.colorFilter = ColorMatrixColorFilter(cm)
      }
      ColorMode.BLACK_AND_WHITE -> {
        val gray = ColorMatrix().apply { setSaturation(0f) }
        val contrast = 2.4f
        val shift = (-0.5f * contrast + 0.5f) * 255f
        val highContrast = ColorMatrix(
          floatArrayOf(
            contrast, 0f, 0f, 0f, shift,
            0f, contrast, 0f, 0f, shift,
            0f, 0f, contrast, 0f, shift,
            0f, 0f, 0f, 1f, 0f
          )
        )
        gray.postConcat(highContrast)
        paint.colorFilter = ColorMatrixColorFilter(gray)
      }
    }
    return paint
  }
}
