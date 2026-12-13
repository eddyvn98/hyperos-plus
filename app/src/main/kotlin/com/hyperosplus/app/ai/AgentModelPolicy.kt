package com.hyperosplus.app.ai

import org.json.JSONObject

internal data class AgentModelOption(val id: String, val effortLevels: List<String>)

internal object AgentModelPolicy {
  private val three = listOf("low", "medium", "high")
  private val four = listOf("low", "medium", "high", "max")

  val options = listOf(
    AgentModelOption("qwen4-max", four),
    AgentModelOption("kimi-k3.1-pro", four),
    AgentModelOption("deepseek-v4-pro", four),
    AgentModelOption("deepseek-v4.1-flash", three),
    AgentModelOption("qwen-plus", four),
    AgentModelOption("glm-5.4", listOf("low", "high", "max")),
    AgentModelOption("qwen3.8-flash", three),
  )

  fun effortLevels(model: String) = options.firstOrNull { it.id == model }?.effortLevels.orEmpty()

  fun normalizeEffort(model: String, effort: String): String? {
    val supported = effortLevels(model)
    if (supported.isEmpty()) return null
    if (effort in supported) return effort
    return when (effort) {
      "max" -> if ("high" in supported) "high" else supported.last()
      "medium" -> if ("high" in supported) "high" else supported.first()
      else -> supported.first()
    }
  }

  fun applyThinking(body: JSONObject, model: String, effort: String, hasImage: Boolean) {
    val normalized = normalizeEffort(model, effort) ?: return
    if (hasImage) return
    body.put("reasoning_effort", normalized)
    if (!model.contains("flash")) body.put("enable_thinking", true)
  }
}
