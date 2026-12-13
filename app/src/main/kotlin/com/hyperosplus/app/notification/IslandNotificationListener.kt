package com.hyperosplus.app.notification

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Android delivers notification objects to this service. We deliberately read only
 * package/key, flags, category, visibility and ranking; never extras, text or sender.
 * Callbacks and all bridge operations run on the main thread (Android API 33).
 */
class IslandNotificationListener : NotificationListenerService() {
  override fun onListenerConnected() {
    super.onListenerConnected()
    NotificationIslandBridge.connect(this)
  }

  override fun onListenerDisconnected() {
    NotificationIslandBridge.disconnect(this)
    super.onListenerDisconnected()
  }

  override fun onDestroy() {
    NotificationIslandBridge.disconnect(this)
    super.onDestroy()
  }

  override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
    if (!NotificationIslandBridge.recordNew(this, sbn)) return
    val notification = sbn.notification
    val excludedFlags = Notification.FLAG_ONGOING_EVENT or
      Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY
    if (notification.flags and excludedFlags != 0 ||
      notification.visibility == Notification.VISIBILITY_SECRET ||
      notification.category in setOf(
        Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS,
        Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_CALL,
        Notification.CATEGORY_ALARM, Notification.CATEGORY_SYSTEM,
      )
    ) return

    val ranking = Ranking()
    if (!rankingMap.getRanking(sbn.key, ranking) ||
      ranking.importance < NotificationManager.IMPORTANCE_DEFAULT ||
      !ranking.matchesInterruptionFilter()
    ) return
    NotificationIslandBridge.deliver(this, sbn.packageName)
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification) {
    NotificationIslandBridge.forget(this, sbn.key)
  }

  internal fun activeKeys(): List<String>? = try {
    activeNotifications?.filter { it.packageName in NotificationApps.labels }?.map { it.key }
  } catch (_: RuntimeException) {
    null
  }
}

/** No replay, queue, persisted notification data, or background FGS start. */
object NotificationIslandBridge {
  private val _connected = MutableStateFlow(false)
  val connected = _connected.asStateFlow()
  private val dedup = NotificationDeduplicator()
  private var listener: IslandNotificationListener? = null
  private var sink: ((String) -> Unit)? = null
  private var disconnected: (() -> Unit)? = null
  private var ready = false

  fun hasAccess(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java)
      .isNotificationListenerAccessGranted(
        ComponentName(context, IslandNotificationListener::class.java),
      )

  internal fun connect(source: IslandNotificationListener) {
    listener = source
    _connected.value = true
    seed()
  }

  internal fun disconnect(source: IslandNotificationListener) {
    if (listener !== source) return
    listener = null
    _connected.value = false
    ready = false
    dedup.clear()
    disconnected?.invoke()
  }

  fun startSession(onPosted: (String) -> Unit, onDisconnected: () -> Unit) {
    sink = onPosted
    disconnected = onDisconnected
    seed()
  }

  fun stopSession() {
    sink = null
    disconnected = null
    ready = false
    dedup.clear()
  }

  private fun seed() {
    ready = false
    dedup.clear()
    if (sink == null) return
    val keys = listener?.activeKeys() ?: return
    // Fail closed if a baseline cannot be fully represented.
    if (!keys.all { dedup.rememberNew(it) }) {
      dedup.clear()
      return
    }
    ready = true
  }

  internal fun recordNew(source: IslandNotificationListener, sbn: StatusBarNotification): Boolean =
    listener === source && ready && sink != null &&
      sbn.packageName in NotificationApps.labels && dedup.rememberNew(sbn.key)

  internal fun forget(source: IslandNotificationListener, key: String) {
    if (listener === source && ready) dedup.forget(key)
  }

  internal fun deliver(source: IslandNotificationListener, packageName: String) {
    if (listener === source && ready) sink?.invoke(packageName)
  }
}
