package com.hyperosplus.app.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.hyperosplus.app.notification.IslandNotificationListener
import com.hyperosplus.app.notification.NotificationIslandBridge

data class MediaSnapshot(
  val token: MediaSession.Token,
  val title: String,
  val artist: String,
  val playing: Boolean,
  val actions: MediaActions,
)

/** Main-thread, opt-in observer. No polling, history, artwork or session creation. */
class MediaSessionMonitor(
  private val context: Context,
  private val onChanged: (MediaSnapshot?) -> Unit,
) {
  private val manager = context.getSystemService(MediaSessionManager::class.java)
  private val component = ComponentName(context, IslandNotificationListener::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private data class Observed(val controller: MediaController, val callback: MediaController.Callback)
  private val observed = LinkedHashMap<MediaSession.Token, Observed>()
  private var registered = false
  private var selected: MediaSnapshot? = null
  private val listener = MediaSessionManager.OnActiveSessionsChangedListener {
    refresh(notify = true)
  }

  fun start() {
    if (registered || !NotificationIslandBridge.hasAccess(context)) return
    try {
      manager.addOnActiveSessionsChangedListener(listener, component, handler)
      registered = true
      // Seed only: enabling, waking, or reconnecting never opens an old track automatically.
      refresh(notify = false)
    } catch (_: RuntimeException) {
      stop()
    }
  }

  fun stop() {
    if (registered) {
      registered = false
      runCatching { manager.removeOnActiveSessionsChangedListener(listener) }
    }
    observed.values.forEach { runCatching { it.controller.unregisterCallback(it.callback) } }
    observed.clear()
    selected = null
  }

  fun current(): MediaSnapshot? {
    if (!registered) return null
    refresh(notify = false)
    return selected
  }

  private fun refresh(notify: Boolean) {
    if (!registered) return
    if (!NotificationIslandBridge.hasAccess(context)) {
      stop()
      if (notify) onChanged(null)
      return
    }
    try {
      val controllers = manager.getActiveSessions(component)
      val tokens = controllers.map { it.sessionToken }.toSet()
      observed.keys.filter { it !in tokens }.forEach { token ->
        observed.remove(token)?.let { it.controller.unregisterCallback(it.callback) }
      }
      controllers.forEach { controller ->
        val token = controller.sessionToken
        if (token !in observed) {
          val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = changed(token)
            override fun onMetadataChanged(metadata: MediaMetadata?) = changed(token)
            override fun onSessionDestroyed() = changed(token)
          }
          controller.registerCallback(callback, handler)
          observed[token] = Observed(controller, callback)
        }
      }
      val candidates = controllers.mapNotNull(::snapshot)
      // Prefer a playing session, then the previously selected paused session,
      // then Android's priority order. Never select stopped/error/unknown states.
      val next = candidates.firstOrNull { it.playing }
        ?: candidates.firstOrNull { it.token == selected?.token }
        ?: candidates.firstOrNull()
      val changed = next != selected
      selected = next
      if (notify && changed) onChanged(next)
    } catch (_: RuntimeException) {
      stop()
      if (notify) onChanged(null)
    }
  }

  private fun changed(token: MediaSession.Token) {
    if (registered && token in observed) refresh(notify = true)
  }

  private fun snapshot(controller: MediaController): MediaSnapshot? {
    val state = controller.playbackState ?: return null
    if (state.state != PlaybackState.STATE_PLAYING && state.state != PlaybackState.STATE_PAUSED) return null
    val metadata = controller.metadata
    val title = safeMediaText(metadata?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
      .ifEmpty { safeMediaText(metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)) }
      .ifEmpty { "Now playing" }
    val artist = safeMediaText(metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST))
    return MediaSnapshot(
      controller.sessionToken, title, artist,
      state.state == PlaybackState.STATE_PLAYING, MediaActions.from(state.actions),
    )
  }

  fun execute(expectedToken: MediaSession.Token, command: MediaCommand) {
    if (!registered || !NotificationIslandBridge.hasAccess(context)) return
    try {
      val fresh = manager.getActiveSessions(component)
      val controller = fresh.firstOrNull { it.sessionToken == expectedToken } ?: return
      if (selected?.token != expectedToken) return
      val snapshot = snapshot(controller) ?: return
      if (!snapshot.actions.supports(command)) return
      if (command == MediaCommand.PLAY && snapshot.playing) return
      if (command == MediaCommand.PAUSE && !snapshot.playing) return
      when (command) {
        MediaCommand.PREVIOUS -> controller.transportControls.skipToPrevious()
        MediaCommand.PLAY -> controller.transportControls.play()
        MediaCommand.PAUSE -> controller.transportControls.pause()
        MediaCommand.NEXT -> controller.transportControls.skipToNext()
      }
    } catch (_: RuntimeException) {
      // Session ended or access changed; never fall back to global media key injection.
      refresh(notify = true)
    }
  }
}
