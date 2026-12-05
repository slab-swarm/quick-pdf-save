package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import com.example.model.PageOrientation
import com.example.model.PaperSize
import com.example.model.QuickPdfSettings
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Converts one or more user-authorized images into a multi-page PDF with EXIF rotation correction,
 * strict aspect-ratio preservation, and safe memory-bounded downsampling (prevents OOM/decompression bombs).
 */
object ImageToPdfEngine {

  private const val MAX_IMAGE_PIXELS = 4_800_000 // ~4.8 MP cap per page for sharp yet OOM-safe decoding
  private const val MAX_IMAGE_SIDE_PX = 2800

  suspend fun convertImageFilesToPdf(
    imageFiles: List<File>,
    outputFile: File,
    settings: QuickPdfSettings,
    onProgress: (current: Int, total: Int) -> Unit = { _, _ -> },
  ): Int {
    require(imageFiles.isNotEmpty()) { "No images selected for PDF conversion." }
    val paint = PdfTransformationEngine.buildColorPaint(settings.colorMode)
    val marginPt = settings.resolvedMarginPt()
    val doc = PdfDocument()
    var pagesWritten = 0

    try {
      imageFiles.forEachIndexed { index, imgFile ->
        coroutineContext.ensureActive()
        onProgress(index + 1, imageFiles.size)

        val bitmap = decodeSafelyWithExif(imgFile) ?: return@forEachIndexed
        try {
          val imgW = bitmap.width.toFloat().coerceAtLeast(1f)
          val imgH = bitmap.height.toFloat().coerceAtLeast(1f)

          val (pageW, pageH) = resolvePageDimensionsForImage(imgW, imgH, settings)
          val (destRect, _) = PdfTransformationEngine.computeAspectPreservingRect(
            sourceWidthPt = imgW * 72f / settings.resolvedDpi().toFloat(),
            sourceHeightPt = imgH * 72f / settings.resolvedDpi().toFloat(),
            targetWidthPt = pageW,
            targetHeightPt = pageH,
            marginPt = marginPt,
            scalingMode = settings.scalingMode,
            customScalePercent = settings.customScalePercent,
            centerH = settings.centerHorizontally,
            centerV = settings.centerVertically,
          )

          val pageInfo = PdfDocument.PageInfo.Builder(
            pageW.roundToInt().coerceAtLeast(72),
            pageH.roundToInt().coerceAtLeast(72),
            pagesWritten + 1
          ).create()
          val page = doc.startPage(pageInfo)
          page.canvas.drawColor(Color.WHITE)
          page.canvas.drawBitmap(bitmap, null, destRect, paint)
          doc.finishPage(page)
          pagesWritten++
        } finally {
          bitmap.recycle()
        }
      }

      require(pagesWritten > 0) { "None of the selected images could be decoded safely." }

      FileOutputStream(outputFile).use { fos ->
        doc.writeTo(fos)
        fos.flush()
      }
    } finally {
      doc.close()
    }
    return pagesWritten
  }

  /**
   * Copies image URIs safely into operation staging dir before decoding so temporary URI permissions
   * never expire mid-conversion.
   */
  fun stageImageUris(
    context: Context,
    uris: List<Uri>,
    operationDir: File,
    tempFileManager: TemporaryFileManager,
    maxSingleImageBytes: Long = 25L * 1024L * 1024L,
  ): List<File> {
    val staged = mutableListOf<File>()
    for ((index, uri) in uris.withIndex()) {
      val file = tempFileManager.createTempFile(operationDir, "img_$index", ".img")
      context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(file).use { out ->
          val buf = ByteArray(16_384)
          var total = 0L
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxSingleImageBytes) {
              throw IllegalArgumentException("Image exceeds maximum safe size (25 MB).")
            }
            out.write(buf, 0, read)
          }
        }
      }
      if (file.exists() && file.length() > 0L) {
        staged += file
      }
    }
    return staged
  }

  private fun decodeSafelyWithExif(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    // Guard against decompression bombs (e.g., 50000x50000 sparse PNG)
    var sampleSize = 1
    while (
      (bounds.outWidth / sampleSize) > MAX_IMAGE_SIDE_PX ||
      (bounds.outHeight / sampleSize) > MAX_IMAGE_SIDE_PX ||
      ((bounds.outWidth.toLong() / sampleSize) * (bounds.outHeight.toLong() / sampleSize)) > MAX_IMAGE_PIXELS
    ) {
      sampleSize *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply {
      inSampleSize = sampleSize
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

    val exifRotation = readExifRotationDegrees(file)
    if (exifRotation == 0) return rawBitmap

    val matrix = Matrix().apply { postRotate(exifRotation.toFloat()) }
    val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
    if (rotated !== rawBitmap) rawBitmap.recycle()
    return rotated
  }

  private fun readExifRotationDegrees(file: File): Int {
    return runCatching {
      val exif = ExifInterface(file.absolutePath)
      when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
      }
    }.getOrDefault(0)
  }

  private fun resolvePageDimensionsForImage(
    imgW: Float,
    imgH: Float,
    settings: QuickPdfSettings,
  ): Pair<Float, Float> {
    if (settings.paperSize == PaperSize.ORIGINAL) {
      // Scale image pixels cleanly to PDF points (72 pt/in) with A4 baseline width
      val baseW = 595.28f
      val proportionalH = (baseW * (imgH / imgW)).coerceIn(144f, 2400f)
      return baseW to proportionalH
    }
    val (targetW, targetH) = settings.resolvedTargetPageSizePt()
    return when (settings.orientation) {
      PageOrientation.PORTRAIT -> minOf(targetW, targetH) to maxOf(targetW, targetH)
      PageOrientation.LANDSCAPE -> maxOf(targetW, targetH) to minOf(targetW, targetH)
      PageOrientation.AUTOMATIC, PageOrientation.PRESERVE_ORIGINAL -> {
        if (imgW > imgH) maxOf(targetW, targetH) to minOf(targetW, targetH)
        else minOf(targetW, targetH) to maxOf(targetW, targetH)
      }
    }
  }
}
