package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.Locale

data class StagedStreamInput(
  val stagedFile: File,
  val displayName: String?,
  val declaredMimeType: String?,
  val detectedType: DetectedContentType,
)

data class ParsedSharePayload(
  val operationDir: File,
  val stagedStreams: List<StagedStreamInput> = emptyList(),
  val urls: List<String> = emptyList(),
  val hasExternalBlobUrl: Boolean = false,
  val dataUrlBytesFile: StagedStreamInput? = null,
  val htmlText: String? = null,
  val plainText: String? = null,
  val subject: String? = null,
  val sourceMimeType: String? = null,
  val streamReadError: String? = null,
) {
  val isEmpty: Boolean
    get() = stagedStreams.isEmpty() &&
      urls.isEmpty() &&
      !hasExternalBlobUrl &&
      dataUrlBytesFile == null &&
      htmlText.isNullOrBlank() &&
      plainText.isNullOrBlank()
}

/**
 * Safely parses ACTION_SEND, ACTION_SEND_MULTIPLE, and ACTION_VIEW intents.
 * Immediately copies authorized content:// streams to private per-operation staging files
 * before temporary Android URI permissions expire.
 */
object ShareIntentParser {

  private const val MAX_STAGED_STREAM_BYTES = 80L * 1024L * 1024L
  private const val MAX_DATA_URL_BYTES = 50L * 1024L * 1024L

  private val urlRegex = Regex(
    "(?:https?|blob)://[^\\s<>\"'\\)\\]]+",
    RegexOption.IGNORE_CASE
  )

  fun isSupportedShareOrViewIntent(intent: Intent?): Boolean {
    val action = intent?.action ?: return false
    return action == Intent.ACTION_SEND ||
      action == Intent.ACTION_SEND_MULTIPLE ||
      action == Intent.ACTION_VIEW
  }

  fun parseAndStage(
    context: Context,
    intent: Intent,
    operationDir: File,
    tempFileManager: TemporaryFileManager,
  ): ParsedSharePayload {
    val mimeType = intent.type
    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()?.takeIf { it.isNotBlank() }
    val extraHtml = intent.getStringExtra(Intent.EXTRA_HTML_TEXT)?.takeIf { it.isNotBlank() }
    val extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()?.takeIf { it.isNotBlank() }

    val uris = collectAuthorizedUris(intent)
    val stagedStreams = mutableListOf<StagedStreamInput>()
    var streamReadError: String? = null

    for ((index, uri) in uris.withIndex()) {
      // Security: never allow arbitrary file:// URIs from external intents
      val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
      if (scheme != "content") {
        if (scheme == "file") {
          streamReadError = "Direct file:// URI blocked for security. Share the file through Android Files or a content provider."
        }
        continue
      }
      val stagedResult = stageContentUri(
        context = context,
        uri = uri,
        index = index,
        declaredMime = context.contentResolver.getType(uri) ?: mimeType,
        operationDir = operationDir,
        tempFileManager = tempFileManager,
      )
      stagedResult.onSuccess { stagedStreams += it }
        .onFailure { err ->
          if (streamReadError == null) {
            streamReadError = err.message ?: "Could not read shared document stream (temporary permission may have expired)."
          }
        }
    }

    // Check for data: URL in text
    var dataUrlStaged: StagedStreamInput? = null
    if (!extraText.isNullOrBlank() && extraText.startsWith("data:", ignoreCase = true)) {
      decodeDataUrlToStage(extraText, operationDir, tempFileManager)?.let {
        dataUrlStaged = it
      }
    }

    // Extract URLs from EXTRA_TEXT and ClipData text
    val textSources = buildList {
      if (!extraText.isNullOrBlank()) add(extraText)
      val clip = intent.clipData
      if (clip != null) {
        for (i in 0 until clip.itemCount) {
          clip.getItemAt(i).text?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
      }
    }

    val extractedUrls = linkedSetOf<String>()
    // Some browsers put the link in a ClipData URI or intent.data alongside an image stream.
    for (uri in listOfNotNull(intent.data) + uris) {
      if (uri.scheme.equals("https", ignoreCase = true)) extractedUrls += uri.toString()
    }
    var hasBlob = false
    for (src in textSources) {
      if (src.startsWith("blob:", ignoreCase = true)) {
        hasBlob = true
      }
      urlRegex.findAll(src).forEach { match ->
        val candidate = match.value.trimEnd('.', ',', ';')
        if (candidate.startsWith("blob:", ignoreCase = true)) {
          hasBlob = true
        } else {
          extractedUrls += candidate
        }
      }
    }

    return ParsedSharePayload(
      operationDir = operationDir,
      stagedStreams = stagedStreams,
      urls = extractedUrls.toList(),
      hasExternalBlobUrl = hasBlob,
      dataUrlBytesFile = dataUrlStaged,
      htmlText = extraHtml,
      plainText = extraText,
      subject = subject,
      sourceMimeType = mimeType,
      streamReadError = streamReadError,
    )
  }

  fun stageContentUri(
    context: Context,
    uri: Uri,
    index: Int,
    declaredMime: String?,
    operationDir: File,
    tempFileManager: TemporaryFileManager,
  ): Result<StagedStreamInput> = runCatching {
    val displayName = queryDisplayName(context, uri)
    val stagedFile = tempFileManager.createTempFile(operationDir, "shared_$index", ".bin")
    val input = context.contentResolver.openInputStream(uri)
      ?: throw SecurityException("Unable to open shared content stream. Permission may have been revoked.")

    var totalBytes = 0L
    input.use { stream ->
      FileOutputStream(stagedFile).use { out ->
        val buf = ByteArray(16_384)
        while (true) {
          val read = stream.read(buf)
          if (read <= 0) break
          totalBytes += read
          if (totalBytes > MAX_STAGED_STREAM_BYTES) {
            throw IllegalArgumentException("Shared file exceeds safe size limit (80 MB).")
          }
          out.write(buf, 0, read)
        }
        out.flush()
      }
    }

    if (totalBytes == 0L) {
      stagedFile.delete()
      throw IllegalArgumentException("Shared file is empty (0 bytes).")
    }

    val detected = DocumentTypeDetector.detectFromFile(stagedFile)
    StagedStreamInput(
      stagedFile = stagedFile,
      displayName = displayName,
      declaredMimeType = declaredMime,
      detectedType = detected,
    )
  }

  fun decodeDataUrlToStage(
    dataUrl: String,
    operationDir: File,
    tempFileManager: TemporaryFileManager,
  ): StagedStreamInput? {
    val commaIdx = dataUrl.indexOf(',')
    if (commaIdx <= 5) return null
    val meta = dataUrl.substring(5, commaIdx)
    val payload = dataUrl.substring(commaIdx + 1)
    if (payload.length > MAX_DATA_URL_BYTES * 2) return null

    val isBase64 = meta.contains(";base64", ignoreCase = true)
    val declaredMime = meta.substringBefore(';').trim().ifBlank { "text/plain" }

    val bytes = runCatching {
      if (isBase64) {
        Base64.decode(payload, Base64.DEFAULT)
      } else {
        URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
      }
    }.getOrNull() ?: return null

    if (bytes.isEmpty() || bytes.size > MAX_DATA_URL_BYTES) return null

    val stagedFile = tempFileManager.createTempFile(operationDir, "data_url", ".bin")
    stagedFile.writeBytes(bytes)
    val detected = DocumentTypeDetector.detectFromBytes(bytes)
    return StagedStreamInput(
      stagedFile = stagedFile,
      displayName = null,
      declaredMimeType = declaredMime,
      detectedType = detected,
    )
  }

  private fun collectAuthorizedUris(intent: Intent): List<Uri> {
    val result = linkedSetOf<Uri>()
    when (intent.action) {
      Intent.ACTION_VIEW -> {
        intent.data?.let { result += it }
      }
      Intent.ACTION_SEND -> {
        getParcelableExtraCompat<Uri>(intent, Intent.EXTRA_STREAM)?.let { result += it }
      }
      Intent.ACTION_SEND_MULTIPLE -> {
        getParcelableArrayListExtraCompat<Uri>(intent, Intent.EXTRA_STREAM)?.forEach { result += it }
      }
    }
    val clip = intent.clipData
    if (clip != null) {
      for (i in 0 until clip.itemCount) {
        clip.getItemAt(i).uri?.let { result += it }
      }
    }
    return result.toList()
  }

  private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) cursor.getString(idx) else null
        } else null
      }
    }.getOrNull()
  }

  @Suppress("DEPRECATION")
  private inline fun <reified T : android.os.Parcelable> getParcelableExtraCompat(intent: Intent, key: String): T? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(key, T::class.java)
    } else {
      intent.getParcelableExtra(key) as? T
    }
  }

  @Suppress("DEPRECATION")
  private inline fun <reified T : android.os.Parcelable> getParcelableArrayListExtraCompat(intent: Intent, key: String): ArrayList<T>? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableArrayListExtra(key, T::class.java)
    } else {
      intent.getParcelableArrayListExtra(key)
    }
  }
}
