package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class MimiOmniProgressSpeechTest{
  @Test fun synthesisUsesSelectedVoiceAndNoConversationHistory(){
    val body=MimiOmniProgressSpeech.requestBody("Đang tìm kiếm thông tin.","Tina")
    assertEquals("qwen3.5-omni-flash",body.getString("model"))
    assertTrue(body.getBoolean("stream"))
    assertEquals("Tina",body.getJSONObject("audio").getString("voice"))
    assertEquals(2,body.getJSONArray("messages").length())
    assertEquals("Đang tìm kiếm thông tin.",body.getJSONArray("messages").getJSONObject(1).getString("content"))
    assertTrue(MimiOmniProgressSpeech.matches("Đang tìm kiếm thông tin.","Đang tìm kiếm thông tin."))
    assertFalse(MimiOmniProgressSpeech.matches("Đang tìm kiếm thông tin.","Đã tìm thấy thông tin."))
  }
}
