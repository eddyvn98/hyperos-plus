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
class MimiCallSettingsUiTest{
  @get:Rule val compose=createComposeRule()
  @Test fun gearOpensSettingsWithoutHangingUp(){
    var hangups=0
    var minimizations=0
    var selectedSpeed=2f
    compose.setContent{
      var speed by remember{mutableStateOf(2f)}
      MaterialTheme{
        MimiCallDialog("Đang nghe","","",false,false,true,false,
          onMute={},onSpeaker={},onHangup={hangups++},onMinimize={minimizations++},onDelegate={},
          speed=speed,onSpeed={speed=it;selectedSpeed=it})
      }
    }
    compose.onNodeWithText("Tốc độ nói").assertDoesNotExist()
    compose.onNodeWithContentDescription("Cài đặt cuộc gọi").performClick()
    compose.onNodeWithText("Tốc độ nói").assertIsDisplayed()
    compose.onNodeWithText("1.5×").performClick()
    compose.onNodeWithText("Xong").performClick()
    compose.onNodeWithText("Tốc độ nói").assertDoesNotExist()
    compose.runOnIdle{assertEquals(1.5f,selectedSpeed);assertEquals(0,hangups);assertEquals(0,minimizations)}
  }
}
