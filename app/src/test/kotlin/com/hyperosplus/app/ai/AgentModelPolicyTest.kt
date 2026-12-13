package com.hyperosplus.app.ai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AgentModelPolicyTest {
  @Test fun requiredAgentWebModelsArePresent() {
    val ids = AgentModelPolicy.options.map { it.id }.toSet()
    assertTrue(ids.containsAll(setOf("qwen4-max", "kimi-k3.1-pro", "deepseek-v4-pro",
      "deepseek-v4.1-flash", "qwen-plus", "glm-5.4", "qwen3.8-flash")))
  }

  @Test fun effortNormalizesPerModel() {
    assertEquals("max", AgentModelPolicy.normalizeEffort("qwen-plus", "max"))
    assertEquals("high", AgentModelPolicy.normalizeEffort("glm-5.4", "medium"))
    assertEquals("high", AgentModelPolicy.normalizeEffort("deepseek-v4.1-flash", "max"))
    assertNull(AgentModelPolicy.normalizeEffort("custom-model", "high"))
  }

  @Test fun thinkingParametersMatchTextImageAndFlash() {
    val text = JSONObject()
    AgentModelPolicy.applyThinking(text, "qwen-plus", "high", false)
    assertEquals("high", text.getString("reasoning_effort"))
    assertTrue(text.getBoolean("enable_thinking"))

    val image = JSONObject()
    AgentModelPolicy.applyThinking(image, "qwen-plus", "high", true)
    assertFalse(image.has("reasoning_effort"))

    val flash = JSONObject()
    AgentModelPolicy.applyThinking(flash, "deepseek-v4.1-flash", "high", false)
    assertEquals("high", flash.getString("reasoning_effort"))
    assertFalse(flash.has("enable_thinking"))
  }
}
