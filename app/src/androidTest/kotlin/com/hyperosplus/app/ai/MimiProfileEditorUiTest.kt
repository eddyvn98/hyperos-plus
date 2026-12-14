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
class MimiProfileEditorUiTest{
  @get:Rule val compose=createComposeRule()
  @Test fun editNameAndSaveOrCancel(){
    var saved=""
    var canceled=0
    compose.setContent{
      var name by remember{mutableStateOf("Mimi")}
      MaterialTheme{
        MimiProfileEditor(name,null,false,"",onName={name=it},onCancel={canceled++},onSave={saved=name},onAvatar={},onCamera={},onReset={})
      }
    }
    compose.onNodeWithText("Mimi").performTextReplacement("Rina")
    compose.onNodeWithText("Lưu").performClick()
    compose.onNodeWithContentDescription("Quay lại hồ sơ").performClick()
    compose.runOnIdle{assertEquals("Rina",saved);assertEquals(1,canceled)}
  }
}
