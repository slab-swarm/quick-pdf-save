package com.example.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.QuickPdfApplication

/**
 * Non-exported BroadcastReceiver handling notification cancellation actions securely.
 */
class QuickPdfActionReceiver : BroadcastReceiver() {

  companion object {
    const val ACTION_CANCEL_JOB = "com.quickpdf.android.ACTION_CANCEL_JOB"
  }

  override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action != ACTION_CANCEL_JOB) return
    val jobId = intent.getStringExtra(QuickPdfNotificationManager.EXTRA_JOB_ID) ?: return
    val app = context.applicationContext as? QuickPdfApplication ?: return
    app.container.conversionJobManager.cancelJob(jobId)
  }
}
