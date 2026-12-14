package com.hyperosplus.app.ai

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class MimiChatUxAndroidTest {
  @get:Rule val compose = createComposeRule()

  private fun samplePngBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    return out.toByteArray()
  }

  @Test fun linkPreviewCardDisplaysSafeHostAndUrl() {
    val url = "https://github.com/eddyvn98/hyperos-plus"
    compose.setContent {
      MaterialTheme {
        MimiLinkPreviewCard(url = url, fetchMetadata = false)
      }
    }
    compose.onNodeWithText("github.com").assertIsDisplayed()
    compose.onNodeWithText(url).assertIsDisplayed()
  }

  @Test fun imageAnnotatorDialogOpensAndConfirms() {
    val input = samplePngBytes()
    var confirmed: ByteArray? = null
    compose.setContent {
      MaterialTheme {
        MimiImageAnnotatorDialog(
          bytes = input,
          onDismiss = {},
          onConfirm = { confirmed = it }
        )
      }
    }
    compose.waitUntil(timeoutMillis = 5_000) {
      compose.onAllNodesWithContentDescription("Xong").fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNodeWithContentDescription("Hình tròn").performClick()
    compose.onNodeWithContentDescription("Xong").performClick()
    compose.waitUntil(timeoutMillis = 5_000) { confirmed != null }
    assertNotNull(confirmed)
    assertTrue(confirmed!!.isNotEmpty())
  }

  @Test fun timelineDisplaysPinnedBannerReadMoreAndQuickEmojiBar() {
    val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    val store = AgentWebHistoryStore(ctx)
    val longAnswer = "Đây là câu trả lời rất dài của Mimi để kiểm tra nút đọc tiếp và thu gọn ngay trong bong bóng chat. ".repeat(12)
    val row = TimelineRow(
      owner = "conv-emu-1",
      position = 0,
      user = "Nhắc mình lịch họp sáng mai",
      answer = longAnswer,
      at = 1_700_000_000_000L,
      answeredAt = 1_700_000_005_000L,
      complete = true
    )
    val userMsg = TimelineMessage(row = row, assistant = false, at = row.at)
    val asstMsg = TimelineMessage(row = row, assistant = true, at = row.answeredAt)
    kotlinx.coroutines.runBlocking {
      store.upsert(AgentWebConversation(id = row.owner, title = "Test", turns = listOf(ChatTurn(row.user, row.answer))))
      store.setMessageFlags(listOf(userMsg.ref), pinned = true)
    }

    compose.setContent {
      MaterialTheme {
        ContinuousTimelineView(
          modifier = Modifier.fillMaxSize(),
          messages = listOf(userMsg, asstMsg),
          runs = emptyMap(),
          revision = 0,
          store = store,
          hasMore = false,
          loading = false,
          query = "",
          unsavedOwners = emptySet(),
          onOlder = {},
          onCopy = {},
          onExport = {},
          onFollowUp = { _, _ -> },
          onStop = {},
          onActivity = {},
          onRetrySave = {},
          onShare = {},
          onReuse = {},
          onDelete = {},
          durableKeys = setOf(userMsg.key, asstMsg.key),
          durableRevision = 0L,
          jumpTarget = null,
          jumpRequest = 0,
          historicalWindow = false,
          onLatest = {},
          onJumpHistory = {},
          onHide = {},
          onMedia = {},
          onRedact = {},
          linkPreviewEnabled = false
        )
      }
    }

    compose.waitUntil(timeoutMillis = 5_000) {
      compose.onAllNodesWithTag("pinned-banner").fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNodeWithTag("pinned-banner").assertIsDisplayed()
    compose.onNodeWithText("Đọc tiếp").assertIsDisplayed().performClick()
    compose.onNodeWithText("Thu gọn").assertIsDisplayed()
    compose.onNodeWithTag("mimi-bubble-incoming").performTouchInput { longClick() }
    compose.onNodeWithText("👍").assertIsDisplayed()
  }
}
