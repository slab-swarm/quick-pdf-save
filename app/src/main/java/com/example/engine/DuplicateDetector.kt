package com.example.engine

import com.example.data.DownloadHistoryEntity
import com.example.data.HistoryRepository

data class DuplicateCheckResult(
  val isDuplicate: Boolean,
  val existingRecord: DownloadHistoryEntity? = null,
)

/**
 * Checks whether an identical PDF (by SHA-256 hash) already exists in local history and is still readable.
 */
class DuplicateDetector(
  private val historyRepository: HistoryRepository,
) {
  suspend fun findIdentical(sha256: String): DuplicateCheckResult {
    if (sha256.isBlank()) return DuplicateCheckResult(false)
    val match = historyRepository.findBySha256(sha256) ?: return DuplicateCheckResult(false)
    val stillExists = historyRepository.isUriReadable(match.contentUri)
    return if (stillExists) {
      DuplicateCheckResult(isDuplicate = true, existingRecord = match)
    } else {
      DuplicateCheckResult(isDuplicate = false)
    }
  }
}
