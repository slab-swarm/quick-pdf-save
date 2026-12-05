package com.example.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.QuickPdfSettings
import com.example.model.SavedDocumentResult
import java.util.Locale

/**
 * Manages QuickPDF notification channels, privacy-aware success/failure/duplicate notifications,
 * progress updates, and Open / Share / Rename / Cancel actions.
 */
class QuickPdfNotificationManager(private val context: Context) {

  companion object {
    const val CHANNEL_DOWNLOADS = "quickpdf_downloads"
    const val CHANNEL_PROGRESS = "quickpdf_progress"

    const val EXTRA_RENAME_HISTORY_ID = "extra_rename_history_id"
    const val EXTRA_JOB_ID = "extra_job_id"
    const val ACTION_OPEN_RENAME = "com.quickpdf.android.ACTION_OPEN_RENAME"

    fun formatBytes(bytes: Long): String {
      return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
      }
    }
  }

  fun ensureChannels() {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val downloadsChannel = NotificationChannel(
      CHANNEL_DOWNLOADS,
      context.getString(R.string.notif_channel_downloads),
      NotificationManager.IMPORTANCE_DEFAULT
    ).apply {
      description = context.getString(R.string.notif_channel_downloads_desc)
      lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
    }

    val progressChannel = NotificationChannel(
      CHANNEL_PROGRESS,
      context.getString(R.string.notif_channel_progress),
      NotificationManager.IMPORTANCE_LOW
    ).apply {
      description = context.getString(R.string.notif_channel_progress_desc)
      setShowBadge(false)
    }

    nm.createNotificationChannel(downloadsChannel)
    nm.createNotificationChannel(progressChannel)
  }

  fun hasNotificationPermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
  }

  fun showProgress(jobId: String, message: String) {
    if (!hasNotificationPermission()) return
    ensureChannels()

    val cancelIntent = Intent(context, QuickPdfActionReceiver::class.java).apply {
      action = QuickPdfActionReceiver.ACTION_CANCEL_JOB
      putExtra(EXTRA_JOB_ID, jobId)
    }
    val cancelPending = PendingIntent.getBroadcast(
      context,
      jobId.hashCode(),
      cancelIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
      .setSmallIcon(R.drawable.ic_notification_pdf)
      .setContentTitle(context.getString(R.string.notif_progress_title))
      .setContentText(message)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setProgress(0, 0, true)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .addAction(0, context.getString(R.string.action_cancel), cancelPending)
      .build()

    runCatching {
      NotificationManagerCompat.from(context).notify(progressNotifId(jobId), notification)
    }
  }

  fun cancelProgress(jobId: String) {
    runCatching {
      NotificationManagerCompat.from(context).cancel(progressNotifId(jobId))
    }
  }

  fun showSuccess(result: SavedDocumentResult, settings: QuickPdfSettings) {
    if (!settings.successNotificationEnabled || !hasNotificationPermission()) return
    ensureChannels()

    val notifId = (result.contentUri.hashCode() and 0x7FFFFFFF).coerceAtLeast(1000)
    val uri = Uri.parse(result.contentUri)

    val openIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, "application/pdf")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val openPending = PendingIntent.getActivity(
      context,
      notifId + 1,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val shareIntent = Intent.createChooser(
      Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      },
      "Share PDF"
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val sharePending = PendingIntent.getActivity(
      context,
      notifId + 2,
      shareIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val renameIntent = Intent(context, MainActivity::class.java).apply {
      action = ACTION_OPEN_RENAME
      putExtra(EXTRA_RENAME_HISTORY_ID, result.historyId)
      addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val renamePending = PendingIntent.getActivity(
      context,
      notifId + 3,
      renameIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val publicVersion = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_notification_pdf)
      .setContentTitle(context.getString(R.string.notif_success_title))
      .setContentText(context.getString(R.string.notif_generic_success_body))
      .build()

    val sizeText = formatBytes(result.fileSizeBytes)
    val pageText = if (result.pageCount == 1) "1 page" else "${result.pageCount} pages"

    val title = if (result.isDuplicateDetected && !settings.genericSuccessNotification) {
      "PDF saved (duplicate detected)"
    } else {
      context.getString(R.string.notif_success_title)
    }

    val contentLine = when {
      settings.genericSuccessNotification -> context.getString(R.string.notif_generic_success_body)
      settings.hideDocumentDetailsInNotif -> result.displayName
      else -> "${result.displayName} • ${result.destinationLabel} • $pageText • $sizeText"
    }

    val bigText = buildString {
      if (settings.genericSuccessNotification) {
        append(context.getString(R.string.notif_generic_success_body))
      } else {
        append(result.displayName)
        if (!settings.hideDocumentDetailsInNotif) {
          append("\n${result.destinationLabel} • $pageText • $sizeText")
        }
        if (!result.protectionNote.isNullOrBlank()) {
          append("\n${context.getString(R.string.notif_protected_badge)}")
        }
      }
    }

    val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_notification_pdf)
      .setContentTitle(title)
      .setContentText(contentLine)
      .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
      .setAutoCancel(true)
      .setContentIntent(openPending)
      .setVisibility(
        if (settings.lockScreenPrivacy) NotificationCompat.VISIBILITY_PRIVATE
        else NotificationCompat.VISIBILITY_PUBLIC
      )
      .setPublicVersion(publicVersion)
      .addAction(0, context.getString(R.string.action_open), openPending)
      .addAction(0, context.getString(R.string.action_share), sharePending)

    if (result.historyId > 0L) {
      builder.addAction(0, context.getString(R.string.action_rename), renamePending)
    }

    runCatching {
      NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }
  }

  fun showDuplicateSkipped(displayName: String, contentUri: String, settings: QuickPdfSettings) {
    if (!settings.successNotificationEnabled || !hasNotificationPermission()) return
    ensureChannels()
    val notifId = (contentUri.hashCode() and 0x7FFFFFFF).coerceAtLeast(2000)
    val openIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse(contentUri), "application/pdf")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val openPending = PendingIntent.getActivity(
      context,
      notifId + 1,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val body = if (settings.genericSuccessNotification) {
      "An identical copy of this PDF is already saved."
    } else {
      "Skipped duplicate — already saved as $displayName"
    }

    val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_notification_pdf)
      .setContentTitle(context.getString(R.string.notif_duplicate_title))
      .setContentText(body)
      .setAutoCancel(true)
      .setContentIntent(openPending)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .addAction(0, context.getString(R.string.action_open), openPending)
      .build()

    runCatching {
      NotificationManagerCompat.from(context).notify(notifId, notification)
    }
  }

  fun showFailure(title: String, explanation: String, settings: QuickPdfSettings) {
    if (!settings.failureNotificationEnabled || !hasNotificationPermission()) return
    ensureChannels()
    val notifId = (System.currentTimeMillis() % 100_000L).toInt() + 5000
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val openPending = PendingIntent.getActivity(
      context,
      notifId,
      openAppIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_notification_pdf)
      .setContentTitle(title.ifBlank { context.getString(R.string.notif_failed_title) })
      .setContentText(explanation)
      .setStyle(NotificationCompat.BigTextStyle().bigText(explanation))
      .setAutoCancel(true)
      .setContentIntent(openPending)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .build()

    runCatching {
      NotificationManagerCompat.from(context).notify(notifId, notification)
    }
  }

  private fun progressNotifId(jobId: String): Int = 500 + (jobId.hashCode() and 0x3FF)
}
