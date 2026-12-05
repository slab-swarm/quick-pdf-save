package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "download_history")
data class DownloadHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val displayName: String,
  val contentUri: String,
  val destinationLabel: String,
  val pageCount: Int,
  val fileSizeBytes: Long,
  val sha256: String,
  val acquisitionMethod: String,
  val preservedOriginalBytes: Boolean,
  val protectionNote: String?,
  val paperSizeSummary: String,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val fileAvailable: Boolean = true,
)

@Dao
interface DownloadHistoryDao {
  @Query("SELECT * FROM download_history ORDER BY createdAtMillis DESC")
  fun observeAll(): Flow<List<DownloadHistoryEntity>>

  @Query("SELECT * FROM download_history ORDER BY createdAtMillis DESC LIMIT :limit")
  fun observeRecent(limit: Int): Flow<List<DownloadHistoryEntity>>

  @Query("SELECT * FROM download_history WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): DownloadHistoryEntity?

  @Query("SELECT * FROM download_history WHERE sha256 = :sha256 ORDER BY createdAtMillis DESC LIMIT 1")
  suspend fun findBySha256(sha256: String): DownloadHistoryEntity?

  @Query("SELECT * FROM download_history")
  suspend fun getAllSnapshot(): List<DownloadHistoryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entity: DownloadHistoryEntity): Long

  @Query("UPDATE download_history SET displayName = :newName, contentUri = :newUri WHERE id = :id")
  suspend fun updateNameAndUri(id: Long, newName: String, newUri: String)

  @Query("UPDATE download_history SET fileAvailable = :available WHERE id = :id")
  suspend fun updateAvailability(id: Long, available: Boolean)

  @Query("DELETE FROM download_history WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM download_history")
  suspend fun deleteAll()
}

@Database(
  entities = [DownloadHistoryEntity::class],
  version = 1,
  exportSchema = false
)
abstract class HistoryDatabase : RoomDatabase() {
  abstract fun downloadHistoryDao(): DownloadHistoryDao

  companion object {
    @Volatile
    private var INSTANCE: HistoryDatabase? = null

    fun getInstance(context: Context): HistoryDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          HistoryDatabase::class.java,
          "quickpdf_local_history.db"
        ).build().also { INSTANCE = it }
      }
    }
  }
}
