package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class ChatIntentTest {
  @Test fun explicitRoutesOnly(){
    assertEquals("Ninh Bình",ChatIntent.videoQuery("Tìm video về Ninh Bình trên Morphe"))
    assertNull(ChatIntent.videoQuery("Morphe là gì?"))
    assertTrue(ChatIntent.nativeAction("Nhắc tôi uống nước sau 30 phút"))
    assertFalse(ChatIntent.nativeAction("Giải thích cách tạo lịch"))
    assertTrue(ChatIntent.capture("Chụp màn hình"))
    assertTrue(ChatIntent.localSearch("Tìm trên máy: báo cáo"))
  }
}
