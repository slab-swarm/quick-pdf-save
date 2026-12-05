package com.example.engine

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.model.QuickPdfSettings
import com.example.model.StorageDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

data class PublishedFileInfo(
  val contentUri: Uri,
  val displayName: String,
  val destinationLabel: String,
  val fileSizeBytes: Long,
  val sha256: String,
)

/**
 * Publishes validated PDFs atomically to Android MediaStore.Downloads (default: Download/ or
 * Download/QuickPDF/) or a user-authorized SAF directory without requesting broad storage permissions.
 * Uses MediaStore IS_PENDING so incomplete files are never exposed as finished downloads.
 */
class DownloadStorageManager(private val context: Context) {

  suspend fun publishPdf(
    validatedSourceFile: File,
    desiredDisplayName: String,
    settings: QuickPdfSettings,
    replaceTargetUri: Uri? = null,
  ): Result<PublishedFileInfo> = withContext(Dispatchers.IO) {
    runCatching {
      require(validatedSourceFile.exists() && validatedSourceFile.length() > 0L) {
        "Staged PDF file is missing or empty."
      }
      checkAvailableStorage(validatedSourceFile.length())

      val safeDesiredName = FilenameGenerator.ensurePdfExtension(
        FilenameGenerator.sanitizeBaseName(desiredDisplayName, stripSensitive = false)
      )

      // Explicit user-confirmed overwrite of an existing QuickPDF-owned/authorized URI
      if (replaceTargetUri != null) {
        return@runCatching overwriteAuthorizedUri(
          sourceFile = validatedSourceFile,
          targetUri = replaceTargetUri,
          displayName = safeDesiredName,
          destinationLabel = settings.storageDestination.label
        )
      }

      if (settings.storageDestination == StorageDestination.CUSTOM_DIRECTORY &&
        settings.customDirectoryUri.isNotBlank()
      ) {
        val treeUri = Uri.parse(settings.customDirectoryUri)
        val hasPersistedGrant = context.contentResolver.persistedUriPermissions.any {
          it.uri == treeUri && it.isWritePermission
        }
        if (hasPersistedGrant) {
          return@runCatching publishToSafTree(
            sourceFile = validatedSourceFile,
            treeUri = treeUri,
            desiredName = safeDesiredName,
            destinationLabel = settings.customDirectoryLabel.ifBlank { "Custom folder" }
          )
        }
        // Gracefully fall back to Downloads if SAF permission was revoked or SD card removed
      }

      val relativePath = when (settings.storageDestination) {
        StorageDestination.DOWNLOADS_QUICKPDF -> "${Environment.DIRECTORY_DOWNLOADS}/QuickPDF/"
        else -> "${Environment.DIRECTORY_DOWNLOADS}/"
      }
      val label = when (settings.storageDestination) {
        StorageDestination.DOWNLOADS_QUICKPDF -> "Download/QuickPDF"
        else -> "Downloads"
      }

      publishToMediaStoreDownloads(
        sourceFile = validatedSourceFile,
        relativePath = relativePath,
        desiredName = safeDesiredName,
        destinationLabel = label,
      )
    }
  }

  private fun publishToMediaStoreDownloads(
    sourceFile: File,
    relativePath: String,
    desiredName: String,
    destinationLabel: String,
  ): PublishedFileInfo {
    val resolver = context.contentResolver
    val finalName = FilenameGenerator.nextDuplicateName(desiredName) { candidate ->
      mediaStoreEntryExists(relativePath, candidate)
    }

    val values = ContentValues().apply {
      put(MediaStore.Downloads.DISPLAY_NAME, finalName)
      put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
      put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
      put(MediaStore.Downloads.IS_PENDING, 1)
    }

    val insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
      ?: throw IOException("Could not create MediaStore Downloads entry.")

    try {
      val writtenSha = streamFileToUriWithSha256(sourceFile, insertedUri)

      // Publish atomically by clearing IS_PENDING only after full write succeeded
      val publishValues = ContentValues().apply {
        put(MediaStore.Downloads.IS_PENDING, 0)
      }
      resolver.update(insertedUri, publishValues, null, null)

      // Re-verify published entry can be reopened and matches exact size & SHA-256
      val verifiedSha = verifyPublishedUri(insertedUri, sourceFile.length(), writtenSha)

      return PublishedFileInfo(
        contentUri = insertedUri,
        displayName = finalName,
        destinationLabel = destinationLabel,
        fileSizeBytes = sourceFile.length(),
        sha256 = verifiedSha,
      )
    } catch (e: Exception) {
      // Clean up incomplete entry immediately so partial PDFs are never published
      runCatching { resolver.delete(insertedUri, null, null) }
      throw e
    }
  }

  private fun publishToSafTree(
    sourceFile: File,
    treeUri: Uri,
    desiredName: String,
    destinationLabel: String,
  ): PublishedFileInfo {
    val resolver = context.contentResolver
    val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)

    val existingNames = listSafChildNames(treeUri, parentDocId)
    val finalName = FilenameGenerator.nextDuplicateName(desiredName) { candidate ->
      existingNames.contains(candidate.lowercase())
    }

    val createdUri = DocumentsContract.createDocument(
      resolver,
      parentDocUri,
      "application/pdf",
      finalName
    ) ?: throw IOException("Could not create document in selected folder. Check folder permissions or storage availability.")

    try {
      val writtenSha = streamFileToUriWithSha256(sourceFile, createdUri)
      val verifiedSha = verifyPublishedUri(createdUri, sourceFile.length(), writtenSha)
      return PublishedFileInfo(
        contentUri = createdUri,
        displayName = finalName,
        destinationLabel = destinationLabel,
        fileSizeBytes = sourceFile.length(),
        sha256 = verifiedSha,
      )
    } catch (e: Exception) {
      runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
      throw e
    }
  }

  private fun overwriteAuthorizedUri(
    sourceFile: File,
    targetUri: Uri,
    displayName: String,
    destinationLabel: String,
  ): PublishedFileInfo {
    val writtenSha = streamFileToUriWithSha256(sourceFile, targetUri)
    val verifiedSha = verifyPublishedUri(targetUri, sourceFile.length(), writtenSha)
    return PublishedFileInfo(
      contentUri = targetUri,
      displayName = displayName,
      destinationLabel = destinationLabel,
      fileSizeBytes = sourceFile.length(),
      sha256 = verifiedSha,
    )
  }

  private fun streamFileToUriWithSha256(sourceFile: File, destUri: Uri): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val outStream = context.contentResolver.openOutputStream(destUri, "wt")
      ?: context.contentResolver.openOutputStream(destUri)
      ?: throw IOException("Unable to open output stream for destination URI.")

    outStream.use { out ->
      sourceFile.inputStream().use { input ->
        val buf = ByteArray(16_384)
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          digest.update(buf, 0, read)
          out.write(buf, 0, read)
        }
        out.flush()
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  private fun verifyPublishedUri(uri: Uri, expectedSize: Long, expectedSha: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    var totalBytes = 0L
    val input = context.contentResolver.openInputStream(uri)
      ?: throw IOException("Saved PDF could not be reopened for verification.")
    input.use { stream ->
      val buf = ByteArray(16_384)
      while (true) {
        val read = stream.read(buf)
        if (read <= 0) break
        totalBytes += read
        digest.update(buf, 0, read)
      }
    }
    if (totalBytes <= 0L || totalBytes != expectedSize) {
      throw IOException("Saved PDF size verification failed (expected $expectedSize bytes, read $totalBytes bytes).")
    }
    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
    if (!actualSha.equals(expectedSha, ignoreCase = true)) {
      throw IOException("Saved PDF integrity checksum mismatch after writing.")
    }
    return actualSha
  }

  private fun mediaStoreEntryExists(relativePath: String, displayName: String): Boolean {
    val normalizedPath = if (relativePath.endsWith("/")) relativePath else "$relativePath/"
    val projection = arrayOf(MediaStore.Downloads._ID)
    val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND (${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} = ?)"
    val args = arrayOf(displayName, normalizedPath, normalizedPath.removeSuffix("/"))
    return runCatching {
      context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        projection,
        selection,
        args,
        null
      )?.use { cursor -> cursor.count > 0 } ?: false
    }.getOrDefault(false)
  }

  private fun listSafChildNames(treeUri: Uri, parentDocId: String): Set<String> {
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val names = mutableSetOf<String>()
    runCatching {
      context.contentResolver.query(
        childrenUri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null,
        null,
        null
      )?.use { cursor ->
        val col = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        while (cursor.moveToNext()) {
          if (col >= 0) {
            cursor.getString(col)?.lowercase()?.let { names += it }
          }
        }
      }
    }
    return names
  }

  fun renameSavedPdf(uriString: String, requestedNewName: String): Result<Pair<String, String>> {
    return runCatching {
      val uri = Uri.parse(uriString)
      val safeNewName = FilenameGenerator.ensurePdfExtension(
        FilenameGenerator.sanitizeBaseName(requestedNewName, stripSensitive = false)
      )
      if (DocumentsContract.isDocumentUri(context, uri)) {
        val renamedUri = DocumentsContract.renameDocument(context.contentResolver, uri, safeNewName)
          ?: throw IOException("Could not rename SAF document.")
        safeNewName to renamedUri.toString()
      } else {
        val values = ContentValues().apply {
          put(MediaStore.Downloads.DISPLAY_NAME, safeNewName)
        }
        val updated = context.contentResolver.update(uri, values, null, null)
        if (updated <= 0) {
          throw IOException("System did not allow renaming this file.")
        }
        safeNewName to uriString
      }
    }
  }

  fun deleteSavedPdf(uriString: String): Result<Unit> {
    return runCatching {
      val uri = Uri.parse(uriString)
      if (DocumentsContract.isDocumentUri(context, uri)) {
        val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
        if (!deleted) throw IOException("Could not delete SAF document.")
      } else {
        val deletedRows = context.contentResolver.delete(uri, null, null)
        if (deletedRows <= 0) {
          // Verify whether file is already absent
          val stillExists = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
          }.getOrDefault(false)
          if (stillExists) throw IOException("System did not allow deleting this file.")
        }
      }
    }
  }

  private fun checkAvailableStorage(neededBytes: Long) {
    val stat = runCatching { StatFs(context.cacheDir.absolutePath) }.getOrNull() ?: return
    val available = stat.availableBytes
    // Require file size + 10 MB safety headroom
    val minRequired = neededBytes + (10L * 1024L * 1024L)
    if (available < minRequired) {
      throw IOException("Insufficient device storage available to save this PDF safely.")
    }
  }

  /**
   * Resolves a Downloads entry URI by ID if needed.
   */
  fun buildDownloadsUri(mediaId: Long): Uri =
    ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, mediaId)
}
