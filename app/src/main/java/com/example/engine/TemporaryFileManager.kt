package com.example.engine

import android.content.Context
import java.io.File
import java.util.UUID

/**
 * Manages isolated private per-operation staging directories inside app cache.
 * Prevents concurrent operations from colliding and automatically sweeps abandoned temp files.
 */
class TemporaryFileManager(private val context: Context) {

  private val stageRoot: File
    get() = File(context.cacheDir, "quickpdf_stage").apply {
      if (!exists()) mkdirs()
    }

  private val exportRoot: File
    get() = File(context.cacheDir, "quickpdf_exports").apply {
      if (!exists()) mkdirs()
    }

  fun createOperationDir(operationId: String = UUID.randomUUID().toString()): File {
    val safeId = operationId.replace(Regex("[^A-Za-z0-9_-]"), "").take(40).ifBlank {
      UUID.randomUUID().toString()
    }
    return File(stageRoot, "op_$safeId").apply {
      mkdirs()
    }
  }

  fun createTempFile(operationDir: File, prefix: String, suffix: String): File {
    if (!operationDir.exists()) operationDir.mkdirs()
    val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "doc" }
    val safeSuffix = suffix.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { ".tmp" }
    val target = File(operationDir, "${safePrefix}_${System.nanoTime()}$safeSuffix")
    // Enforce canonical containment within stageRoot to block path traversal
    val canonicalRoot = stageRoot.canonicalPath
    require(target.canonicalPath.startsWith(canonicalRoot)) { "Unsafe temporary file path." }
    return target
  }

  fun createExportFile(filename: String): File {
    val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "quickpdf_settings.json" }
    val target = File(exportRoot, safeName)
    require(target.canonicalPath.startsWith(exportRoot.canonicalPath)) { "Unsafe export path." }
    return target
  }

  fun deleteOperationDir(operationDir: File?) {
    if (operationDir == null) return
    runCatching {
      if (operationDir.canonicalPath.startsWith(stageRoot.canonicalPath)) {
        operationDir.deleteRecursively()
      }
    }
  }

  /**
   * Cleans abandoned staging directories older than maxAgeMillis (default 2 hours),
   * or all temporary files when forceAll = true.
   */
  fun sweepAbandonedFiles(maxAgeMillis: Long = 2L * 60L * 60L * 1000L, forceAll: Boolean = false): Long {
    var freedBytes = 0L
    val now = System.currentTimeMillis()
    listOf(stageRoot, exportRoot).forEach { root ->
      root.listFiles()?.forEach { child ->
        val age = now - child.lastModified()
        if (forceAll || age >= maxAgeMillis) {
          freedBytes += calculateDirectorySize(child)
          child.deleteRecursively()
        }
      }
    }
    return freedBytes
  }

  fun totalTempSizeBytes(): Long {
    return calculateDirectorySize(stageRoot) + calculateDirectorySize(exportRoot)
  }

  private fun calculateDirectorySize(file: File): Long {
    if (!file.exists()) return 0L
    if (file.isFile) return file.length()
    return file.listFiles()?.sumOf { calculateDirectorySize(it) } ?: 0L
  }
}
