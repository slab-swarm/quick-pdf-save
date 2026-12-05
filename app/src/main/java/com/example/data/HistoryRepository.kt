package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class HistoryRepository(
  private val context: Context,
  private val dao: DownloadHistoryDao,
) {
  val allHistory: Flow<List<DownloadHistoryEntity>> = dao.observeAll()
  val recentHistory: Flow<List<DownloadHistoryEntity>> = dao.observeRecent(5)

  suspend fun recordDownload(entity: DownloadHistoryEntity): Long = dao.insert(entity)

  suspend fun getById(id: Long): DownloadHistoryEntity? = dao.getById(id)

  suspend fun findBySha256(sha256: String): DownloadHistoryEntity? = dao.findBySha256(sha256)

  suspend fun updateNameAndUri(id: Long, newName: String, newUri: String) {
    dao.updateNameAndUri(id, newName, newUri)
  }

  suspend fun removeFromHistory(id: Long) {
    dao.deleteById(id)
  }

  suspend fun clearAllHistory() {
    dao.deleteAll()
  }

  /**
   * Checks real content URI existence for all stored history items so externally moved or deleted
   * files are accurately reflected without deleting user records automatically.
   */
  suspend fun refreshAvailability(): Int = withContext(Dispatchers.IO) {
    val items = dao.getAllSnapshot()
    var availableCount = 0
    for (item in items) {
      val exists = isUriReadable(item.contentUri)
      if (exists) availableCount++
      if (exists != item.fileAvailable) {
        dao.updateAvailability(item.id, exists)
      }
    }
    availableCount
  }

  fun isUriReadable(uriString: String): Boolean {
    return try {
      val uri = Uri.parse(uriString)
      context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
        fd.length != 0L
      } ?: false
    } catch (_: Exception) {
      false
    }
  }
}
