package com.hyperosplus.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.hyperosplus.app.MainActivity
import com.hyperosplus.app.R
import com.hyperosplus.app.core.IslandSettingsStore
import com.hyperosplus.app.island.IslandOverlayController
import com.hyperosplus.app.island.IslandState
import com.hyperosplus.app.island.IslandStateMachine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class IslandForegroundService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val stateMachine = IslandStateMachine()
  private lateinit var settingsStore: IslandSettingsStore
  private lateinit var overlayController: IslandOverlayController
  private var receiverRegistered = false
  private var lastBatteryPercent = 100

  private val eventReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      when (intent.action) {
        Intent.ACTION_SCREEN_OFF -> overlayController.dismiss(immediate = true)
        Intent.ACTION_BATTERY_CHANGED -> {
          val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
          val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
          lastBatteryPercent = if (scale > 0) level * 100 / scale else 0
          val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
          stateMachine.onBatteryChanged(plugged, lastBatteryPercent)?.let(::showState)
        }
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    _isRunning.value = true
    settingsStore = IslandSettingsStore(this)
    overlayController = IslandOverlayController(this)
    createNotificationChannel()
    startForeground(NOTIFICATION_ID, buildNotification())
    registerReceiver(
      eventReceiver,
      IntentFilter().apply {
        addAction(Intent.ACTION_BATTERY_CHANGED)
        addAction(Intent.ACTION_SCREEN_OFF)
      },
    )
    receiverRegistered = true
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_PREVIEW -> showState(stateMachine.preview(lastBatteryPercent))
    }
    return START_STICKY
  }

  override fun onDestroy() {
    _isRunning.value = false
    if (receiverRegistered) {
      runCatching { unregisterReceiver(eventReceiver) }
      receiverRegistered = false
    }
    overlayController.dismiss(immediate = true)
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun showState(state: IslandState) {
    serviceScope.launch {
      overlayController.show(state, settingsStore.settings.first())
    }
  }

  private fun createNotificationChannel() {
    val channel = NotificationChannel(
      CHANNEL_ID,
      "HyperIsland service",
      NotificationManager.IMPORTANCE_LOW,
    ).apply { description = "Keeps HyperIsland ready for charging events" }
    getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
  }

  private fun buildNotification(): android.app.Notification {
    val openIntent = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val stopIntent = PendingIntent.getService(
      this,
      1,
      Intent(this, IslandForegroundService::class.java).setAction(ACTION_STOP),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_island_status)
      .setContentTitle("HyperIsland is ready")
      .setContentText("Charging events will appear near the camera")
      .setContentIntent(openIntent)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setOngoing(true)
      .setSilent(true)
      .addAction(0, "Stop", stopIntent)
      .build()
  }

  companion object {
    private const val CHANNEL_ID = "hyperisland_service"
    private const val NOTIFICATION_ID = 41
    private const val ACTION_PREVIEW = "com.hyperosplus.app.action.PREVIEW"
    private const val ACTION_STOP = "com.hyperosplus.app.action.STOP"
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    @JvmStatic
    fun start(context: Context) {
      ContextCompat.startForegroundService(context, Intent(context, IslandForegroundService::class.java))
    }

    @JvmStatic
    fun preview(context: Context) {
      ContextCompat.startForegroundService(
        context,
        Intent(context, IslandForegroundService::class.java).setAction(ACTION_PREVIEW),
      )
    }

    @JvmStatic
    fun stop(context: Context) {
      context.startService(
        Intent(context, IslandForegroundService::class.java).setAction(ACTION_STOP),
      )
    }
  }
}
