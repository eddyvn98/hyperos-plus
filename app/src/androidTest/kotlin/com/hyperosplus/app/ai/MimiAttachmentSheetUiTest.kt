package com.hyperosplus.app.ai

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MimiAttachmentSheetUiTest{
  @get:Rule val compose=createComposeRule()
  @Test fun footerVisibleAtBothHeights(){
    compose.setContent{MaterialTheme{
      MimiAttachmentSheet(true,true,true,0,onPermission={},onCamera={},onSystemGallery={},onSystemFiles={},onSelect={},onDismiss={},liveCamera=false)
    }}
    compose.onNodeWithTag("attachment-tabs").assertIsDisplayed()
    compose.onNodeWithContentDescription("Mở toàn màn hình").performClick()
    compose.onNodeWithTag("attachment-tabs").assertIsDisplayed()
    compose.onNodeWithText("Files").performClick()
    compose.onNodeWithText("Bộ nhớ trong").assertIsDisplayed()
    compose.onNodeWithText("Nhiều tài liệu").assertDoesNotExist()
    compose.onNodeWithContentDescription("Mở bộ chọn hệ thống").assertDoesNotExist()
    compose.onNodeWithContentDescription("Thu gọn").performClick()
    compose.onNodeWithTag("attachment-tabs").assertIsDisplayed()
  }
}
