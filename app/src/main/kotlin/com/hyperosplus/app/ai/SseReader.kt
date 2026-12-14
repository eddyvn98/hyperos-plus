package com.hyperosplus.app.ai

import java.io.InputStream
import java.io.ByteArrayOutputStream
import org.json.JSONObject
import org.json.JSONArray

internal sealed interface StreamUpdate {
  data class Delta(val text: String) : StreamUpdate
  data class Usage(val tokens: Int) : StreamUpdate
  data object Done : StreamUpdate
}

/** Bound SSE input. Keep provider continuation metadata in RAM only when tools are enabled. */
internal class SseReader(private val input: InputStream, private val allowTools: Boolean = false) {
  private data class ToolParts(val id: StringBuilder = StringBuilder(), val name: StringBuilder = StringBuilder(), val arguments: StringBuilder = StringBuilder())
  private val reasoning = StringBuilder()
  private var encrypted: String? = null
  private val toolParts = sortedMapOf<Int, ToolParts>()
  private var completed = false

  private fun accumulateTools(delta: JSONObject?) {
    val calls = delta?.optJSONArray("tool_calls") ?: return
    if (calls.length() == 0) return
    if (!allowTools) throw AiFailure("Phản hồi chứa công cụ chưa được cấp.")
    for (i in 0 until calls.length()) {
      val call = calls.getJSONObject(i)
      val index = call.optInt("index", -1)
      if (index !in 0..11) throw AiFailure("Chỉ số công cụ không hợp lệ.")
      if (call.optString("type", "function") !in setOf("", "function")) throw AiFailure("Loại công cụ không hợp lệ.")
      val parts = toolParts.getOrPut(index) { ToolParts() }
      (call.opt("id") as? String)?.takeIf { it.isNotEmpty() }?.let { id ->
        if (parts.id.toString() != id) parts.id.append(id)
      }
      if (parts.id.length > 256) throw AiFailure("ID công cụ vượt giới hạn.")
      val function = call.optJSONObject("function") ?: continue
      (function.opt("name") as? String)?.let { parts.name.append(it) }
      when (val raw = function.opt("arguments")) {
        is String -> parts.arguments.append(raw)
        is JSONObject -> parts.arguments.append(raw.toString())
      }
      if (parts.name.length > 100 || parts.arguments.length > 24_000) throw AiFailure("Tham số công cụ vượt giới hạn.")
    }
  }

  internal fun completedToolChoice(): JSONObject? {
    if (!completed || toolParts.isEmpty()) return null
    val calls = JSONArray()
    val ids = mutableSetOf<String>()
    for (parts in toolParts.values) {
      val id = parts.id.toString()
      if (id.isBlank() || !ids.add(id)) throw AiFailure("Thiếu hoặc trùng ID công cụ.")
      calls.put(JSONObject().put("id", id).put("type", "function").put("function", JSONObject()
        .put("name", parts.name.toString()).put("arguments", parts.arguments.toString())))
    }
    val message = JSONObject().put("role", "assistant").put("tool_calls", calls)
    if (reasoning.isNotEmpty()) message.put("reasoning_content", reasoning.toString())
    encrypted?.let { message.put("encrypted_content", it) }
    return JSONObject().put("finish_reason", finishReason).put("message", message)
  }
  private var total = 0
  private var events = 0
  private var finishReason:String?=null
  private val pending = ArrayDeque<StreamUpdate>()
  private fun line(): String? {
    val buffer = ByteArrayOutputStream()
    while (true) {
      val b = input.read()
      if (b < 0) return if (buffer.size() == 0) null else buffer.toString("UTF-8")
      require(++total <= AiPolicy.MAX_REPLY_BYTES)
      if (b == 10) return buffer.toString("UTF-8").trimEnd('\r')
      require(buffer.size() < 128_000)
      buffer.write(b)
    }
  }
  fun next(): StreamUpdate? {
    if (pending.isNotEmpty()) return pending.removeFirst()
    while (true) {
      val raw = line() ?: return null
      if (!raw.startsWith("data:")) continue
      require(++events <= 20_000)
      val data = raw.substringAfter(':').trim()
      if (data == "[DONE]") {
        if (allowTools && finishReason == "tool_calls" && toolParts.isEmpty()) throw AiFailure("Model báo gọi công cụ nhưng không gửi tham số.")
        if (toolParts.isNotEmpty() && finishReason !in setOf("tool_calls", "stop")) throw AiFailure("Kế hoạch công cụ chưa hoàn tất.")
        if (finishReason != null && finishReason != "stop" && !(allowTools && finishReason == "tool_calls")) throw AiFailure("Phản hồi chưa hoàn tất ("+finishReason+"). Nội dung đang hiển thị có thể thiếu.")
        completed = true
        return StreamUpdate.Done
      }
      val obj = JSONObject(data)
      if (obj.has("error")) throw AiFailure("API streaming trả lỗi.")
      val choice=obj.optJSONArray("choices")?.optJSONObject(0)
      val reason=choice?.opt("finish_reason") as? String
      if(!reason.isNullOrBlank())finishReason=reason
      val deltaObject = choice?.optJSONObject("delta")
      if (allowTools) {
        (deltaObject?.opt("reasoning_content") as? String)?.let { reasoning.append(it) }
        (deltaObject?.opt("encrypted_content") as? String)?.let { encrypted = it }
      }
      accumulateTools(deltaObject)
      val delta = deltaObject?.opt("content") as? String
      val tokens = obj.optJSONObject("usage")?.optInt("total_tokens", -1)?.takeIf { it >= 0 }
      if (!delta.isNullOrEmpty()) pending.add(StreamUpdate.Delta(delta))
      if (tokens != null) pending.add(StreamUpdate.Usage(tokens))
      if (pending.isNotEmpty()) return pending.removeFirst()
    }
  }
}
