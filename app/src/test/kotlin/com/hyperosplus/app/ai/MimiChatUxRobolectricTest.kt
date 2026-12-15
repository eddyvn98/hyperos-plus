package com.hyperosplus.app.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class MimiChatUxRobolectricTest {
  @get:Rule val compose = createComposeRule()

  private fun samplePngBytes(): ByteArray {
    val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    return out.toByteArray()
  }

  @Test fun tappingLinkPreviewDispatchesItsExactUriWithoutPrefetch() {
    val url = "https://example.com/mimi-test?step=1"
    val opened = mutableListOf<String>()
    val handler = object : UriHandler {
      override fun openUri(uri: String) { opened.add(uri) }
    }
    compose.setContent {
      CompositionLocalProvider(LocalUriHandler provides handler) {
        MaterialTheme { MimiLinkPreviewCard(url = url, fetchMetadata = false) }
      }
    }
    compose.onNodeWithText("example.com").assertIsDisplayed()
    compose.onNodeWithText(url, useUnmergedTree = true).assertIsDisplayed()
    compose.runOnIdle { assertTrue(opened.isEmpty()) }
    compose.onNode(hasClickAction() and hasAnyDescendant(hasText(url)), useUnmergedTree = true).performClick()
    compose.runOnIdle { assertEquals(listOf(url), opened) }
  }

  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Test fun draggingThenConfirmingPaintsNewPixelsAndPreservesTheInput() {
    val input = samplePngBytes()
    val before = input.copyOf()
    val confirmed = java.util.concurrent.atomic.AtomicReference<ByteArray>()
    compose.setContent {
      MaterialTheme {
        MimiImageAnnotatorDialog(bytes = input, onDismiss = {}, onConfirm = { confirmed.set(it) })
      }
    }
    compose.waitUntil(timeoutMillis = 5_000) {
      compose.onAllNodesWithContentDescription("Ảnh đang chú thích").fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNodeWithContentDescription("Vẽ").performClick()
    compose.onNodeWithContentDescription("Ảnh đang chú thích").performTouchInput {
      swipe(Offset(center.x-width*.29f, center.y-height*.08f), Offset(center.x+width*.29f, center.y+height*.08f), 550)
    }
    compose.onNodeWithContentDescription("Hoàn tác").assertIsEnabled()
    compose.onNodeWithContentDescription("Xong").performClick()
    compose.waitUntil(timeoutMillis = 8_000) { confirmed.get() != null }
    val output = requireNotNull(confirmed.get())
    assertFalse("Confirmation returned the original image unchanged", before.contentEquals(output))
    assertArrayEquals("Annotation must not modify the original attachment bytes", before, input)
    val original = requireNotNull(BitmapFactory.decodeByteArray(input,0,input.size))
    val rendered = requireNotNull(BitmapFactory.decodeByteArray(output,0,output.size))
    assertEquals(original.width, rendered.width)
    assertEquals(original.height, rendered.height)
    assertEquals(Color.BLUE, original.getPixel(60,40))
    val redPixels=(0 until rendered.height).sumOf { y ->
      (0 until rendered.width).count { x ->
        val color=rendered.getPixel(x,y)
        Color.red(color)>160 && Color.green(color)<115 && Color.blue(color)<115
      }
    }
    assertTrue("Expected a visible red stroke, not only image re-encoding (pixels=$redPixels)", redPixels>=25)
  }

  @Test fun attachmentSheetShowsAlbumDropdownAndFilesTab() {
    compose.setContent {
      MaterialTheme {
        MimiAttachmentSheet(
          canMedia = true,
          canFiles = true,
          canDocuments = true,
          permissionRevision = 0,
          onPermission = {},
          onCamera = {},
          onSystemGallery = {},
          onSystemFiles = {},
          onSelect = {},
          onDismiss = {},
          liveCamera = false,
          onCaption = {}
        )
      }
    }
    compose.onNodeWithContentDescription("Mở toàn màn hình").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    compose.onNodeWithContentDescription("Thu gọn").assertIsDisplayed()
    compose.onNodeWithText("Files").performSemanticsAction(SemanticsActions.OnClick)
    compose.onNodeWithText("Bộ nhớ trong").assertIsDisplayed()
    compose.onAllNodesWithText("Bộ sưu tập").onLast().performSemanticsAction(SemanticsActions.OnClick)
    compose.onNodeWithContentDescription("Chọn album").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
    compose.onNodeWithText("Tất cả").assertExists()
  }

  @Test fun timelineDisplaysPinnedBannerReadMoreToggleAndQuickEmojiBar() {
    val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    val store = AgentWebHistoryStore(ctx)
    val longAnswer = "Đây là câu trả lời rất dài của Mimi để kiểm tra nút đọc tiếp và thu gọn ngay trong bong bóng chat. ".repeat(12)
    val row = TimelineRow(
      owner = "conv-ui-1",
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
    compose.onNodeWithText("❤️").assertIsDisplayed()
  }

  @Test fun profileDialogSwitchesToVoiceCallHistoryTabCleanly() {
    val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    val store = AgentWebHistoryStore(ctx)
    compose.setContent {
      MaterialTheme {
        MimiProfileDialog(
          name = "Mimi",
          avatar = null,
          store = store,
          revision = 0L,
          onClose = {},
          onCall = {},
          onSettings = {},
          onArtifacts = {},
          onBeginEdit = {},
          onCancelEdit = {},
          onSaveEdit = {},
          onAvatar = {},
          onCamera = {},
          onResetAvatar = {},
          onOpen = {},
          onJump = {},
          onLink = {}
        )
      }
    }
    compose.onNodeWithText("Thoại").assertIsDisplayed().performClick()
    compose.waitForIdle()
  }
}
