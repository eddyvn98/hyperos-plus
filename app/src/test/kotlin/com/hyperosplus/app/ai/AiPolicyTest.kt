package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class AiPolicyTest {
  @Test fun onlyOfficialSingaporeEndpoint() {
    assertEquals("https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions", AiPolicy.endpoint(AiPolicy.DEFAULT_ENDPOINT))
    assertNotNull(AiPolicy.endpoint("https://ws-123.ap-southeast-1.maas.aliyuncs.com/compatible-mode/v1"))
    listOf("http://dashscope-intl.aliyuncs.com/compatible-mode/v1",
      "https://dashscope-intl.aliyuncs.com.evil.example/compatible-mode/v1",
      "https://evil.example/compatible-mode/v1",
      "https://user@dashscope-intl.aliyuncs.com/compatible-mode/v1",
      "https://dashscope-intl.aliyuncs.com:443/compatible-mode/v1",
      "https://dashscope-intl.aliyuncs.com/compatible-mode/v1?key=abc"
    ).forEach { assertNull(AiPolicy.endpoint(it)) }
  }
  @Test fun limitsModelAndHeader() {
    assertTrue(AiPolicy.validModel("qwen3-vl-plus"))
    assertFalse(AiPolicy.validModel("bad model"))
    assertFalse(AiPolicy.validKey("sk-123456789\r\nX: abc"))
    assertTrue(AiPolicy.validKey("sk-example-only-123"))
  }
  @Test fun remindersBounded() {
    assertTrue(AiPolicy.validReminder(10, "Test"))
    assertFalse(AiPolicy.validReminder(0, "Test"))
    assertFalse(AiPolicy.validReminder(1441, "Test"))
    assertFalse(AiPolicy.validReminder(10, "a".repeat(161)))
    assertFalse(AiPolicy.validReminder(10, "bad\nlabel"))
  }
}
