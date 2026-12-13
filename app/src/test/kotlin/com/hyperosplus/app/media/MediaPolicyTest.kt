package com.hyperosplus.app.media

import android.media.session.PlaybackState
import org.junit.Assert.*
import org.junit.Test

class MediaPolicyTest {
  @Test fun unsupportedCommandsAreDisabled() {
    val actions = MediaActions.from(0L)
    MediaCommand.entries.forEach { assertFalse(actions.supports(it)) }
  }

  @Test fun explicitPlayAndNextOnly() {
    val actions = MediaActions.from(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_SKIP_TO_NEXT)
    assertTrue(actions.supports(MediaCommand.PLAY))
    assertTrue(actions.supports(MediaCommand.NEXT))
    assertFalse(actions.supports(MediaCommand.PAUSE))
    assertFalse(actions.supports(MediaCommand.PREVIOUS))
  }

  @Test fun playPauseActionAllowsBothTransitions() {
    val actions = MediaActions.from(PlaybackState.ACTION_PLAY_PAUSE)
    assertTrue(actions.play)
    assertTrue(actions.pause)
    assertFalse(actions.next)
  }

  @Test fun mediaTextIsBoundedAndPlain() {
    assertEquals("A B C", safeMediaText("A\nB\u202EC"))
    assertEquals(120, safeMediaText("a".repeat(200)).length)
    assertEquals("", safeMediaText(null))
  }
}
