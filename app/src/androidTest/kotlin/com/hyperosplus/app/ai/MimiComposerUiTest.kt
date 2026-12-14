package com.hyperosplus.app.ai

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MimiComposerUiTest {
  @get:Rule val compose=createComposeRule()
  @Test fun compactComposerKeepsMicAndSendSeparate(){
    var sent=""
    var mic=0
    compose.setContent{
      var draft by remember{mutableStateOf("")}
      MaterialTheme{
        AgentWebComposer(draft,"qwen-plus","medium",true,true,false,"",null,
          onValueChange={draft=it},onModel={},onEffort={},onTools={},onMic={mic++},
          onSend={sent=draft;draft=""},onStop={},minimal=true,queueAllowed=true)
      }
    }
    compose.onNodeWithTag("agent-send").assertIsNotEnabled()
    compose.onNodeWithTag("agent-mic").performClick()
    compose.onNodeWithTag("agent-input").performTextInput("xin chao")
    compose.onNodeWithTag("agent-send").assertIsEnabled().performClick()
    compose.runOnIdle{assertEquals(1,mic);assertEquals("xin chao",sent)}
    compose.onNodeWithTag("agent-send").assertIsNotEnabled()
  }
  @Test fun replyPreviewCanBeDismissedWithoutLosingDraft(){
    compose.setContent{
      var quote by remember{mutableStateOf<MimiMessageQuote?>(MimiMessageQuote(MimiMessageRef("owner",1,true),"response"))}
      MaterialTheme{
        AgentWebComposer("draft","qwen-plus","medium",true,true,false,"",null,
          onValueChange={},onModel={},onEffort={},onTools={},onMic={},onSend={},onStop={},minimal=true,
          replyQuote=quote,onCancelReply={quote=null})
      }
    }
    compose.onNodeWithText("Trả lời Mimi").assertIsDisplayed()
    compose.onNodeWithContentDescription("Bỏ trả lời").performClick()
    compose.onNodeWithText("Trả lời Mimi").assertDoesNotExist()
    compose.onNodeWithTag("agent-input").assertTextContains("draft")
  }
}
