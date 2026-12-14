package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class MimiOmniProgressSpeechTest{
  @Test fun usesValidatedEndpointExactlyOnce(){
    assertEquals("https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions",MimiOmniProgressSpeech.requestUrl(AiPolicy.DEFAULT_ENDPOINT))
    assertNull(MimiOmniProgressSpeech.requestUrl("https://example.org/compatible-mode/v1"))
  }
  @Test fun announcesOnlyCompleteSourceBearingSentence(){
    val text="Một mô hình AI mới vừa được công bố công khai."
    val source="https://example.com/news"
    assertEquals(MimiCallAgent.PRELIMINARY+text,MimiCallAgent.evidenceSpeech(WebEvidence(text,listOf(source))))
    assertEquals("",MimiCallAgent.evidenceSpeech(WebEvidence(text,emptyList())))
    assertEquals("",MimiCallAgent.evidenceSpeech(WebEvidence(text.removeSuffix("."),listOf(source))))
    assertEquals("",MimiCallAgent.evidenceSpeech(WebEvidence(text,listOf("file:///private"))))
  }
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
