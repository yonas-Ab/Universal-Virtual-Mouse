package com.example.core.cursor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.VirtualMouseApp
import com.example.core.model.CursorEngineState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CursorForegroundService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val engine = (application as? VirtualMouseApp)?.container?.cursorEngine

    when (intent?.action) {
      ACTION_TOGGLE_PAUSE -> {
        engine?.togglePause()
      }
      ACTION_EMERGENCY_STOP -> {
        engine?.emergencyStop()
        stopSelfCompat()
        return START_NOT_STICKY
      }
    }

    val state = engine?.telemetry?.value?.state ?: CursorEngineState.ACTIVE
    val notification = buildNotification(state)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
    _isRunningFlow.value = true
    return START_STICKY
  }

  override fun onDestroy() {
    _isRunningFlow.value = false
    super.onDestroy()
  }

  private fun stopSelfCompat() {
    _isRunningFlow.value = false
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.notification_channel_description)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(state: CursorEngineState): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val pauseIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, CursorForegroundService::class.java).setAction(ACTION_TOGGLE_PAUSE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        2,
        Intent(this, CursorForegroundService::class.java).setAction(ACTION_EMERGENCY_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val isPaused = state == CursorEngineState.PAUSED
    val title =
      if (isPaused) getString(R.string.notification_title_paused)
      else getString(R.string.notification_title_active)

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_menu_mylocation)
      .setContentTitle(title)
      .setContentText("Tap to open controls or use Quick Stop anytime")
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openIntent)
      .addAction(
        android.R.drawable.ic_media_pause,
        if (isPaused) getString(R.string.action_resume) else getString(R.string.action_pause),
        pauseIntent,
      )
      .addAction(
        android.R.drawable.ic_delete,
        getString(R.string.action_emergency_stop),
        stopIntent,
      )
      .build()
  }

  companion object {
    const val CHANNEL_ID = "virtual_cursor_pipeline"
    const val NOTIFICATION_ID = 4201
    const val ACTION_START_OR_UPDATE = "com.example.action.START_OR_UPDATE"
    const val ACTION_TOGGLE_PAUSE = "com.example.action.TOGGLE_PAUSE"
    const val ACTION_EMERGENCY_STOP = "com.example.action.EMERGENCY_STOP"

    private val _isRunningFlow = MutableStateFlow(false)
    val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()
  }
}
