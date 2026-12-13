package com.hyperosplus.app.service

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.hyperosplus.app.MainActivity
import com.hyperosplus.app.R
import com.hyperosplus.app.core.IslandSettings
import com.hyperosplus.app.core.IslandSettingsStore
import com.hyperosplus.app.island.IslandOverlayController
import com.hyperosplus.app.island.IslandState
import com.hyperosplus.app.island.IslandMode
import com.hyperosplus.app.notification.NotificationApps
import com.hyperosplus.app.notification.NotificationIslandBridge
import com.hyperosplus.app.media.MediaSessionMonitor
import com.hyperosplus.app.media.MediaSnapshot
import com.hyperosplus.app.recovery.RecoveryStore
import com.hyperosplus.app.recovery.RecoveryTrigger
import com.hyperosplus.app.recovery.RecoveryEnvironment
import com.hyperosplus.app.recovery.RecoveryPolicy
import com.hyperosplus.app.island.IslandStateMachine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class IslandForegroundService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val stateMachine = IslandStateMachine()
  private val eventCoordinator = IslandEventCoordinator()
  private val cachedSettings = MutableStateFlow<IslandSettings?>(null)
  private lateinit var settingsStore: IslandSettingsStore
  private lateinit var overlayController: IslandOverlayController
  private lateinit var appOpsManager: AppOpsManager
  private lateinit var keyguardManager: KeyguardManager
  private lateinit var powerManager: PowerManager
  private var pendingShowJob: Job? = null
  private var receiverRegistered = false
  private var watchingAppOps = false
  private var callbacksRegistered = false
  private var lastBatteryPercent = 100
  private var latestStartId = 0
  private var notificationTicket: IslandEventTicket? = null
  private var notificationPackage: String? = null
  private lateinit var mediaMonitor: MediaSessionMonitor
  private lateinit var recoveryStore: RecoveryStore
  private var activeTicket: IslandEventTicket? = null
  private var activeKind: ActiveKind? = null

  private enum class ActiveKind { PREVIEW, CHARGING, NOTIFICATION, MEDIA }

  private val eventReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      when (intent.action) {
        Intent.ACTION_SCREEN_OFF -> {
          invalidateTransientEvent()
          mediaMonitor.stop()
        }
        Intent.ACTION_SCREEN_ON -> {
          if (keyguardManager.isKeyguardLocked) invalidateTransientEvent()
          syncMediaMonitor()
        }
        Intent.ACTION_USER_PRESENT -> syncMediaMonitor()
        Intent.ACTION_BATTERY_CHANGED -> {
          val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
          val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
          lastBatteryPercent = if (scale > 0) {
            (level * 100 / scale).coerceIn(0, 100)
          } else {
            0
          }
          val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
          val state = stateMachine.onBatteryChanged(plugged, lastBatteryPercent)
          if (state != null && notificationTicket == null && canAcceptTransientEvent()) {
            eventCoordinator.beginRunningEvent(nowMs())?.let { ticket ->
              showState(state, ticket)
            }
          }
        }
      }
    }
  }

  private val appOpsListener = AppOpsManager.OnOpChangedListener { op, packageName ->
    if (op == AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW && packageName == this.packageName) {
      serviceScope.launch {
        if (!Settings.canDrawOverlays(this@IslandForegroundService)) stopIsland()
      }
    }
  }

  private val componentCallbacks = object : ComponentCallbacks {
    override fun onConfigurationChanged(newConfig: Configuration) {
      invalidateTransientEvent()
      syncMediaMonitor()
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() = Unit
  }

  override fun onCreate() {
    super.onCreate()
    settingsStore = IslandSettingsStore(this)
    recoveryStore = RecoveryStore(this)
    overlayController = IslandOverlayController(this)
    appOpsManager = getSystemService(AppOpsManager::class.java)
    keyguardManager = getSystemService(KeyguardManager::class.java)
    powerManager = getSystemService(PowerManager::class.java)
    mediaMonitor = MediaSessionMonitor(this, ::onMediaChanged)
    createNotificationChannel()
    startForeground(NOTIFICATION_ID, buildNotification())
    registerReceiver(
      eventReceiver,
      IntentFilter().apply {
        addAction(Intent.ACTION_BATTERY_CHANGED)
        addAction(Intent.ACTION_SCREEN_OFF)
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_USER_PRESENT)
      },
    )
    receiverRegistered = true
    appOpsManager.startWatchingMode(
      AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
      packageName,
      appOpsListener,
    )
    watchingAppOps = true
    registerComponentCallbacks(componentCallbacks)
    callbacksRegistered = true
    serviceScope.launch {
      settingsStore.settings.collect { settings ->
        cachedSettings.value = settings
        if (notificationPackage?.let { it !in settings.notificationPackages } == true) {
          invalidateTransientEvent()
        }
        syncMediaMonitor()
      }
    }
    serviceScope.launch {
      NotificationIslandBridge.connected.collect { connected ->
        if (!connected && activeKind == ActiveKind.MEDIA) invalidateTransientEvent()
        syncMediaMonitor()
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    latestStartId = startId
    if (!Settings.canDrawOverlays(this)) {
      stopIsland()
      return START_NOT_STICKY
    }
    when (intent?.action) {
      ACTION_STOP -> stopIsland()
      ACTION_START -> {
        // Require visible service notification permission on explicit Start too.
        if (!RecoveryEnvironment.read(this).notificationsAllowed) {
          stopIsland()
          return START_NOT_STICKY
        }
        // Only an explicit Start arms future recovery.
        if (!recoveryStore.setArmed(true)) {
          android.util.Log.w("HyperIsland", "Could not persist recovery start state")
        }
        enterRunning()
      }
      ACTION_BOOT, null -> {
        val trigger = if (intent == null) RecoveryTrigger.SYSTEM_RESTART else RecoveryTrigger.BOOT
        if (eventCoordinator.mode == IslandServiceMode.STOPPED) {
          if (RecoveryPolicy.canRestore(
              recoveryStore.read(), trigger, RecoveryEnvironment.read(this),
            )
          ) {
            enterRunning()
          } else {
            // Do not clear preferences on a temporary OEM restriction.
            stopSelfResult(startId)
          }
        }
      }
      ACTION_REFRESH_POLICY -> {
        if (eventCoordinator.mode == IslandServiceMode.STOPPED) stopSelfResult(startId)
      }
      ACTION_MEDIA -> {
        if (eventCoordinator.mode != IslandServiceMode.RUNNING) {
          if (eventCoordinator.mode == IslandServiceMode.STOPPED) stopSelfResult(startId)
        } else {
          syncMediaMonitor()
          if (canUseMedia()) mediaMonitor.current()?.let(::onMediaChanged)
        }
      }
      ACTION_PREVIEW -> {
        if (!RecoveryEnvironment.read(this).notificationsAllowed) {
          if (eventCoordinator.mode == IslandServiceMode.STOPPED) stopSelfResult(startId)
          return START_NOT_STICKY
        }
        clearNotificationTracking()
        val ticket = eventCoordinator.beginPreview(nowMs())
        publishRunningState()
        if (canAcceptTransientEvent()) {
          showState(stateMachine.preview(lastBatteryPercent), ticket)
        } else {
          invalidateTransientEvent()
        }
      }
      else -> {
        if (eventCoordinator.mode == IslandServiceMode.STOPPED) stopSelfResult(startId)
      }
    }
    return if (
      eventCoordinator.mode == IslandServiceMode.RUNNING &&
      RecoveryPolicy.canRestore(
        recoveryStore.read(), RecoveryTrigger.SYSTEM_RESTART, RecoveryEnvironment.read(this),
      )
    ) START_STICKY else START_NOT_STICKY
  }

  private fun enterRunning() {
    if (eventCoordinator.mode == IslandServiceMode.RUNNING) return
    pendingShowJob?.cancel()
    pendingShowJob = null
    clearNotificationTracking()
    eventCoordinator.startRunning()
    activeTicket = null
    activeKind = null
    overlayController.dismiss(immediate = true)
    publishRunningState()
    NotificationIslandBridge.startSession(
      onPosted = ::onIslandNotification,
      onDisconnected = {
        if (notificationTicket != null) invalidateTransientEvent()
      },
    )
    syncMediaMonitor()
  }

  override fun onDestroy() {
    mediaMonitor.stop()
    NotificationIslandBridge.stopSession()
    clearNotificationTracking()
    pendingShowJob?.cancel()
    pendingShowJob = null
    eventCoordinator.stop()
    publishRunningState()
    if (receiverRegistered) {
      runCatching { unregisterReceiver(eventReceiver) }
      receiverRegistered = false
    }
    if (watchingAppOps) {
      appOpsManager.stopWatchingMode(appOpsListener)
      watchingAppOps = false
    }
    if (callbacksRegistered) {
      unregisterComponentCallbacks(componentCallbacks)
      callbacksRegistered = false
    }
    overlayController.dismiss(immediate = true)
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun canAcceptTransientEvent(): Boolean =
    Settings.canDrawOverlays(this) &&
      powerManager.isInteractive &&
      !keyguardManager.isKeyguardLocked &&
      resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

  private fun onIslandNotification(packageName: String) {
    val label = NotificationApps.labels[packageName] ?: return
    if (packageName !in (cachedSettings.value?.notificationPackages ?: emptySet())) return
    if (!NotificationIslandBridge.hasAccess(this) || !canAcceptTransientEvent()) return
    val ticket = eventCoordinator.beginRunningEvent(nowMs()) ?: return
    notificationTicket = ticket
    notificationPackage = packageName
    showState(IslandState(IslandMode.NOTIFICATION, lastBatteryPercent, label), ticket)
  }

  private fun clearNotificationTracking() {
    notificationTicket = null
    notificationPackage = null
  }

  private fun canUseMedia(): Boolean =
    eventCoordinator.mode == IslandServiceMode.RUNNING &&
      cachedSettings.value?.mediaEnabled == true &&
      NotificationIslandBridge.connected.value &&
      NotificationIslandBridge.hasAccess(this) &&
      canAcceptTransientEvent()

  private fun syncMediaMonitor() {
    if (canUseMedia()) {
      mediaMonitor.start()
    } else {
      if (activeKind == ActiveKind.MEDIA) invalidateTransientEvent()
      mediaMonitor.stop()
    }
  }

  private fun onMediaChanged(snapshot: MediaSnapshot?) {
    if (!canUseMedia() || snapshot == null) {
      if (activeKind == ActiveKind.MEDIA) invalidateTransientEvent()
      return
    }
    // Notifications, charging, and explicitly requested Preview take priority.
    if (activeKind != null && activeKind != ActiveKind.MEDIA) return
    val settings = cachedSettings.value ?: return
    val ticket = eventCoordinator.beginRunningEvent(nowMs()) ?: return
    pendingShowJob?.cancel()
    pendingShowJob = null
    activeTicket = ticket
    activeKind = ActiveKind.MEDIA
    val shown = overlayController.showMedia(
      snapshot, settings,
      onCommand = { command ->
        // A stale control must not affect a newly selected media session.
        if (activeTicket == ticket && canUseMedia()) {
          mediaMonitor.execute(snapshot.token, command)
        }
      },
      onFinished = { finishEvent(ticket) },
    )
    if (!shown) finishEvent(ticket)
  }

  private fun showState(state: IslandState, ticket: IslandEventTicket) {
    activeTicket = ticket
    activeKind = when (state.mode) {
      IslandMode.PREVIEW -> ActiveKind.PREVIEW
      IslandMode.CHARGING -> ActiveKind.CHARGING
      IslandMode.NOTIFICATION -> ActiveKind.NOTIFICATION
    }
    pendingShowJob?.cancel()
    val job = serviceScope.launch {
      val settings = withTimeoutOrNull(SETTINGS_WAIT_TIMEOUT_MS) {
        cachedSettings.filterNotNull().first()
      }
      if (
        settings == null ||
        !eventCoordinator.isValid(ticket, nowMs()) ||
        !canAcceptTransientEvent() ||
        (state.mode == IslandMode.NOTIFICATION &&
          (!NotificationIslandBridge.hasAccess(this@IslandForegroundService) ||
            notificationPackage !in (settings?.notificationPackages ?: emptySet())))
      ) {
        finishEvent(ticket)
        return@launch
      }
      val shown = overlayController.show(state, settings) {
        finishEvent(ticket)
      }
      if (!shown) finishEvent(ticket)
    }
    pendingShowJob = job
    job.invokeOnCompletion {
      if (pendingShowJob === job) pendingShowJob = null
    }
  }

  private fun finishEvent(ticket: IslandEventTicket) {
    if (activeTicket == ticket) {
      activeTicket = null
      activeKind = null
    }
    if (notificationTicket == ticket) clearNotificationTracking()
    if (eventCoordinator.complete(ticket)) {
      publishRunningState()
      stopSelfResult(latestStartId)
    }
  }

  private fun invalidateTransientEvent() {
    activeTicket = null
    activeKind = null
    clearNotificationTracking()
    pendingShowJob?.cancel()
    pendingShowJob = null
    val shouldStop = eventCoordinator.invalidateTransientEvent()
    publishRunningState()
    overlayController.dismiss(immediate = true)
    if (shouldStop) stopSelfResult(latestStartId)
  }

  private fun stopIsland() {
    if (!recoveryStore.setArmed(false)) {
      android.util.Log.w("HyperIsland", "Could not persist recovery stop state")
    }
    mediaMonitor.stop()
    activeTicket = null
    activeKind = null
    NotificationIslandBridge.stopSession()
    clearNotificationTracking()
    pendingShowJob?.cancel()
    pendingShowJob = null
    eventCoordinator.stop()
    publishRunningState()
    overlayController.dismiss(immediate = true)
    stopSelf()
  }

  private fun publishRunningState() {
    _serviceMode.value = eventCoordinator.mode
    _isRunning.value = eventCoordinator.mode == IslandServiceMode.RUNNING
  }

  private fun nowMs(): Long = SystemClock.elapsedRealtime()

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
      .setContentText("Charging, notifications and optional media controls")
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
    private const val SETTINGS_WAIT_TIMEOUT_MS = 5_000L
    private const val ACTION_PREVIEW = "com.hyperosplus.app.action.PREVIEW"
    private const val ACTION_STOP = "com.hyperosplus.app.action.STOP"
    private const val ACTION_START = "com.hyperosplus.app.action.START"
    private const val ACTION_BOOT = "com.hyperosplus.app.action.BOOT"
    private const val ACTION_REFRESH_POLICY = "com.hyperosplus.app.action.REFRESH_POLICY"
    private const val ACTION_MEDIA = "com.hyperosplus.app.action.MEDIA"
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    private val _serviceMode = MutableStateFlow(IslandServiceMode.STOPPED)
    val serviceMode: StateFlow<IslandServiceMode> = _serviceMode.asStateFlow()

    @JvmStatic
    fun start(context: Context) {
      ContextCompat.startForegroundService(context, Intent(context, IslandForegroundService::class.java).setAction(ACTION_START))
    }

    internal fun restoreAfterBoot(context: Context) {
      ContextCompat.startForegroundService(
        context, Intent(context, IslandForegroundService::class.java).setAction(ACTION_BOOT),
      )
    }

    internal fun refreshRecoveryPolicy(context: Context) {
      if (serviceMode.value != IslandServiceMode.RUNNING) return
      context.startService(
        Intent(context, IslandForegroundService::class.java).setAction(ACTION_REFRESH_POLICY),
      )
    }

    @JvmStatic
    fun preview(context: Context) {
      ContextCompat.startForegroundService(
        context,
        Intent(context, IslandForegroundService::class.java).setAction(ACTION_PREVIEW),
      )
    }

    @JvmStatic
    fun showMedia(context: Context) {
      if (serviceMode.value != IslandServiceMode.RUNNING) return
      context.startService(
        Intent(context, IslandForegroundService::class.java).setAction(ACTION_MEDIA),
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
