package com.hyperosplus.app.ai

import java.io.InputStream
import java.io.ByteArrayOutputStream
import org.json.JSONObject

internal sealed interface StreamUpdate {
  data class Delta(val text: String) : StreamUpdate
  data class Usage(val tokens: Int) : StreamUpdate
  data object Done : StreamUpdate
}

/** Bound total bytes, per-line bytes and event count. Ignore reasoning_content. */
internal class SseReader(private val input: InputStream) {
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
        if(finishReason!=null&&finishReason!="stop")throw AiFailure("Phản hồi chưa hoàn tất ("+finishReason+"). Nội dung đang hiển thị có thể thiếu.")
        return StreamUpdate.Done
      }
      val obj = JSONObject(data)
      if (obj.has("error")) throw AiFailure("API streaming trả lỗi.")
      val choice=obj.optJSONArray("choices")?.optJSONObject(0)
      val reason=choice?.opt("finish_reason") as? String
      if(!reason.isNullOrBlank())finishReason=reason
      val delta = choice?.optJSONObject("delta")
        ?.opt("content") as? String
      val tokens = obj.optJSONObject("usage")?.optInt("total_tokens", -1)?.takeIf { it >= 0 }
      if (!delta.isNullOrEmpty()) pending.add(StreamUpdate.Delta(delta))
      if (tokens != null) pending.add(StreamUpdate.Usage(tokens))
      if (pending.isNotEmpty()) return pending.removeFirst()
    }
  }
}
