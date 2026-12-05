package com.example

import android.app.Application
import com.example.data.HistoryDatabase
import com.example.data.HistoryRepository
import com.example.data.SettingsRepository
import com.example.engine.ConversionJobManager
import com.example.engine.DocumentAcquisitionEngine
import com.example.engine.DownloadStorageManager
import com.example.engine.DuplicateDetector
import com.example.engine.SecureDownloadHandler
import com.example.engine.TemporaryFileManager
import com.example.notification.QuickPdfNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Lightweight manual dependency container (no heavy DI framework overhead).
 */
class QuickPdfContainer(application: Application) {
  val settingsRepository = SettingsRepository(application)
  val historyDatabase = HistoryDatabase.getInstance(application)
  val historyRepository = HistoryRepository(application, historyDatabase.downloadHistoryDao())
  val tempFileManager = TemporaryFileManager(application)
  val secureDownloadHandler = SecureDownloadHandler(application)
  val acquisitionEngine = DocumentAcquisitionEngine(secureDownloadHandler, tempFileManager)
  val duplicateDetector = DuplicateDetector(historyRepository)
  val storageManager = DownloadStorageManager(application)
  val notificationManager = QuickPdfNotificationManager(application)
  val conversionJobManager = ConversionJobManager(
    context = application,
    settingsRepository = settingsRepository,
    historyRepository = historyRepository,
    tempFileManager = tempFileManager,
    acquisitionEngine = acquisitionEngine,
    duplicateDetector = duplicateDetector,
    storageManager = storageManager,
    notificationManager = notificationManager,
  )
}

class QuickPdfApplication : Application() {

  lateinit var container: QuickPdfContainer
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    container = QuickPdfContainer(this)
    container.notificationManager.ensureChannels()
    // Sweep abandoned staging files on cold start cleanly in the background
    appScope.launch {
      container.tempFileManager.sweepAbandonedFiles(forceAll = false)
    }
  }
}
