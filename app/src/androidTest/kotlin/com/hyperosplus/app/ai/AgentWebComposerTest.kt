package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@RunWith(AndroidJUnit4::class)
class AgentWebComposerTest {
  private val compose = createAndroidComposeRule<MimiComposeTestActivity>()
  @get:Rule val rules:RuleChain = RuleChain.outerRule(Timeout.seconds(90)).around(compose)

  @Test fun controlsStayInPlaceWhenDraftAndRunningChange() {
    val draft = mutableStateOf("")
    val busy = mutableStateOf(false)
    var sent = 0
    var stopped = 0
    compose.setContent {
      HyperOSPlusTheme {
        Box(Modifier.fillMaxWidth()) {
          AgentWebComposer(draft.value, "qwen4-max", "medium", !busy.value, !busy.value,
            busy.value, "", null, { draft.value = it }, {}, {}, {}, {}, { sent++ }, { stopped++ })
        }
      }
    }
    val tags = listOf("agent-model", "agent-effort", "agent-mic", "agent-send")
    fun horizontalBounds() = tags.map { tag ->
      compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let { it.left to it.right }
    }
    val initial = horizontalBounds()
    compose.onNodeWithTag("agent-send").assertIsNotEnabled()
    compose.onNodeWithTag("agent-input").performTextInput("Synthetic")
    compose.onNodeWithTag("agent-send").assertIsEnabled().performClick()
    compose.runOnIdle { assertEquals(1, sent) }
    assertEquals(initial, horizontalBounds())
    compose.runOnIdle { busy.value = true }
    compose.onNodeWithTag("agent-mic").assertIsNotEnabled()
    compose.onNodeWithTag("agent-send").assertIsEnabled().performClick()
    compose.runOnIdle { assertEquals(1, stopped) }
    assertEquals(initial, horizontalBounds())
  }

  @Test fun settingsHomeOpensOnlySelectedSection() {
    var selected = AgentSettingsSection.ROOT
    compose.setContent {
      HyperOSPlusTheme {
        AgentSettingsHome("qwen4-max", "medium", "system", false, 2) { selected = it }
      }
    }
    compose.onNodeWithText("Kết nối DashScope").performClick()
    compose.runOnIdle { assertEquals(AgentSettingsSection.CONNECTION, selected) }
    compose.onNodeWithText("Bảo mật và quyền").performClick()
    compose.runOnIdle { assertEquals(AgentSettingsSection.SECURITY, selected) }
  }
  @Test fun compactSettingsValueOpensSelection() {
    var opened = false
    compose.setContent {
      HyperOSPlusTheme {
        AgentSettingValue("Giao diện", "Hệ thống", onClick = { opened = true })
      }
    }
    compose.onNodeWithText("Giao diện").performClick()
    compose.runOnIdle { assertEquals(true, opened) }
  }

  @Test fun headerDoesNotDuplicateVoiceControl() {
    compose.setContent {
      HyperOSPlusTheme {
        AgentWebTopBar("New chat", true) {}
      }
    }
    compose.onNodeWithContentDescription("Open chats").assertExists()
    compose.onNodeWithContentDescription("Voice input").assertDoesNotExist()
  }

  @Test fun assistantContentUsesEntireChatWidth() {
    compose.setContent {
      HyperOSPlusTheme {
        Box(Modifier.fillMaxWidth().then(Modifier.testTag("response-host"))) {
          androidx.compose.foundation.layout.Column {
            AgentWebMessageList(emptyList(), "Synthetic question", "A full-width answer",
              false, {}, {}, mascotState = MascotState.IDLE)
          }
        }
      }
    }
    fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    val host = bounds("response-host")
    val response = bounds("agent-assistant-response")
    val content = bounds("agent-assistant-content")
    assertEquals(host.left, response.left, 1f)
    assertEquals(host.right, response.right, 1f)
    assertEquals(response.left, content.left, 1f)
    assertEquals(response.right, content.right, 1f)
    compose.onNodeWithText("A full-width answer").assertExists()
  }
}
