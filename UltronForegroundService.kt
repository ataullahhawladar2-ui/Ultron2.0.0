package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.UltronApp

/**
 * Foreground microphone service keeping ULTRON 20.0 responsive with a partial
 * wake lock and a low-importance persistent notification featuring a Stop action.
 */
class UltronForegroundService : Service() {

  private var wakeLock: PowerManager.WakeLock? = null

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
    acquireWakeLock()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        (application as? UltronApp)?.controller?.setSystemActive(false)
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_UPDATE -> {
        val status = intent.getStringExtra(EXTRA_STATUS)
          ?: getString(R.string.notification_status_standby)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(status))
        return START_STICKY
      }
      else -> {
        val status = intent?.getStringExtra(EXTRA_STATUS)
          ?: getString(R.string.notification_status_standby)
        startInForeground(status)
        return START_STICKY
      }
    }
  }

  private fun startInForeground(status: String) {
    val notification = buildNotification(status)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun buildNotification(statusText: String): Notification {
    val openIntent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openPending = PendingIntent.getActivity(
      this,
      0,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val stopIntent = Intent(this, UltronForegroundService::class.java).apply {
      action = ACTION_STOP
    }
    val stopPending = PendingIntent.getService(
      this,
      1,
      stopIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(getString(R.string.notification_title))
      .setContentText(statusText)
      .setContentIntent(openPending)
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .addAction(0, getString(R.string.notification_action_stop), stopPending)
      .build()
  }

  private fun createNotificationChannel() {
    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
    val channel = NotificationChannel(
      CHANNEL_ID,
      getString(R.string.notification_channel_name),
      NotificationManager.IMPORTANCE_LOW
    ).apply {
      description = getString(R.string.notification_channel_description)
      setShowBadge(false)
    }
    manager.createNotificationChannel(channel)
  }

  private fun acquireWakeLock() {
    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    wakeLock = pm.newWakeLock(
      PowerManager.PARTIAL_WAKE_LOCK,
      "ultron:core_wakelock"
    ).apply {
      setReferenceCounted(false)
      acquire(10 * 60 * 1000L) // Safety timeout renewed on active sessions
    }
  }

  override fun onDestroy() {
    wakeLock?.let { lock ->
      if (lock.isHeld) runCatching { lock.release() }
    }
    wakeLock = null
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val CHANNEL_ID = "ultron_core_channel"
    private const val NOTIFICATION_ID = 2001
    const val ACTION_START = "com.ultron.assistant.ACTION_START"
    const val ACTION_UPDATE = "com.ultron.assistant.ACTION_UPDATE"
    const val ACTION_STOP = "com.ultron.assistant.ACTION_STOP"
    private const val EXTRA_STATUS = "status_text"

    fun start(context: Context, statusText: String) {
      val intent = Intent(context, UltronForegroundService::class.java).apply {
        action = ACTION_START
        putExtra(EXTRA_STATUS, statusText)
      }
      runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun updateStatus(context: Context, statusText: String) {
      val intent = Intent(context, UltronForegroundService::class.java).apply {
        action = ACTION_UPDATE
        putExtra(EXTRA_STATUS, statusText)
      }
      runCatching { context.startService(intent) }
    }

    fun stop(context: Context) {
      val intent = Intent(context, UltronForegroundService::class.java)
      runCatching { context.stopService(intent) }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
      val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
      return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatteryOptimizationSettings(context: Context) {
      val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      runCatching { context.startActivity(intent) }.onFailure {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
      }
    }
  }
}
