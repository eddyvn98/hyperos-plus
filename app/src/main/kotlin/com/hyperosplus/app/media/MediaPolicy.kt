package com.hyperosplus.app.media

import android.media.session.PlaybackState

enum class MediaCommand { PREVIOUS, PLAY, PAUSE, NEXT }

data class MediaActions(
  val previous: Boolean,
  val play: Boolean,
  val pause: Boolean,
  val next: Boolean,
) {
  fun supports(command: MediaCommand): Boolean = when (command) {
    MediaCommand.PREVIOUS -> previous
    MediaCommand.PLAY -> play
    MediaCommand.PAUSE -> pause
    MediaCommand.NEXT -> next
  }

  companion object {
    fun from(mask: Long): MediaActions {
      fun has(action: Long) = mask and action != 0L
      val toggle = has(PlaybackState.ACTION_PLAY_PAUSE)
      return MediaActions(
        previous = has(PlaybackState.ACTION_SKIP_TO_PREVIOUS),
        play = has(PlaybackState.ACTION_PLAY) || toggle,
        pause = has(PlaybackState.ACTION_PAUSE) || toggle,
        next = has(PlaybackState.ACTION_SKIP_TO_NEXT),
      )
    }
  }
}

internal fun safeMediaText(value: CharSequence?, maxLength: Int = 120): String =
  value?.take(maxLength)?.map { char ->
    if (char.isISOControl() || Character.getType(char) == Character.FORMAT.toInt()) ' ' else char
  }?.joinToString("")?.trim().orEmpty()

/** Input is in Android priority order; prefer playback, then retain a paused selection. */
internal fun <T, K> selectMediaCandidate(
  candidates: List<T>,
  previous: K?,
  key: (T) -> K,
  isPlaying: (T) -> Boolean,
): T? = candidates.firstOrNull(isPlaying)
  ?: candidates.firstOrNull { previous != null && key(it) == previous }
  ?: candidates.firstOrNull()
