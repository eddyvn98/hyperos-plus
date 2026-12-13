package com.hyperosplus.app.ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AgentWebComposerTest {
  @get:Rule val compose = createComposeRule()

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
    val initial = tags.map { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
    compose.onNodeWithTag("agent-send").assertIsNotEnabled()
    compose.onNodeWithTag("agent-input").performTextInput("Synthetic")
    compose.onNodeWithTag("agent-send").assertIsEnabled().performClick()
    compose.runOnIdle { assertEquals(1, sent) }
    assertEquals(initial, tags.map { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot })
    compose.runOnIdle { busy.value = true }
    compose.onNodeWithTag("agent-mic").assertIsNotEnabled()
    compose.onNodeWithTag("agent-send").assertIsEnabled().performClick()
    compose.runOnIdle { assertEquals(1, stopped) }
    assertEquals(initial, tags.map { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot })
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
}
