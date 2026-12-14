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
  @Test fun liveHeaderShowsCallAndNotAttachment(){
    compose.setContent{
      MaterialTheme{AgentWebTopBar("Mimi",true,onMenu={},onSearch={},onCall={})}
    }
    compose.onNodeWithContentDescription("Gọi Mimi").assertIsDisplayed()
    compose.onNodeWithContentDescription("Thư viện").assertDoesNotExist()
    compose.onNodeWithContentDescription("Ảnh, tệp và âm thanh").assertDoesNotExist()
  }
  @Test fun telegramCameraSwitchesToSendAndBack(){
    var camera=0
    var send=0
    compose.setContent{
      var draft by remember{mutableStateOf("")}
      MaterialTheme{AgentWebComposer(draft,"qwen-plus","medium",true,true,false,"",null,
        onValueChange={draft=it},onModel={},onEffort={},onTools={},onMic={},onSend={send++;draft=""},onStop={},minimal=true,onCamera={camera++})}
    }
    compose.onNodeWithTag("agent-camera").assert(hasAnyAncestor(hasTestTag("agent-input-shell"))).assertIsEnabled().performClick()
    compose.onNodeWithTag("agent-send").assertDoesNotExist()
    compose.onNodeWithTag("agent-input").performTextInput("xin chao")
    compose.onNodeWithTag("agent-camera").assertDoesNotExist()
    compose.onNodeWithTag("agent-send").assert(hasAnyAncestor(hasTestTag("agent-input-shell"))).assertIsEnabled().performClick()
    compose.onNodeWithTag("agent-camera").assertExists()
    compose.runOnIdle{assertEquals(1,camera);assertEquals(1,send)}
  }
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
  @Test fun multiplePreviewsCanBeRemovedIndividuallyAndSendWorksDuringDictation(){
    var sends=0
    var adds=0
    compose.setContent{
      var photos by remember{mutableStateOf(listOf(byteArrayOf(1),byteArrayOf(2)))}
      MaterialTheme{
        AgentWebComposer("xin chào","qwen-plus","medium",true,true,false,"",null,
          onValueChange={},onModel={},onEffort={},onTools={adds++},onMic={},onSend={sends++},onStop={},minimal=true,
          photoDrafts=photos,onRemovePhoto={index->photos=photos.filterIndexed{i,_->i!=index}},dictating=true)
      }
    }
    compose.onNodeWithTag("agent-add").performClick()
    compose.onNodeWithTag("remove-photo-0").performClick()
    compose.onNodeWithTag("remove-photo-1").assertDoesNotExist()
    compose.onNodeWithTag("remove-photo-0").assertExists()
    compose.onNodeWithTag("agent-send").assertIsEnabled().performClick()
    compose.runOnIdle{assertEquals(1,adds);assertEquals(1,sends)}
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
