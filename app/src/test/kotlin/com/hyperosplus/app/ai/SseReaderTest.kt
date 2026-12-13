package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class SseReaderTest {
  @Test fun textAndUsageAndDone() {
    val raw = """
      data: {"choices":[{"delta":{"reasoning_content":"private","content":"Hello"}}]}
      
      data: {"choices":[],"usage":{"total_tokens":7}}
      
      data: [DONE]
    """.trimIndent()
    val reader = SseReader(raw.byteInputStream())
    assertEquals(StreamUpdate.Delta("Hello"), reader.next())
    assertEquals(StreamUpdate.Usage(7), reader.next())
    assertEquals(StreamUpdate.Done, reader.next())
    assertNull(reader.next())
  }
  @Test fun ignoresReasoningAndKeepalive() {
    val reader = (": ping\ndata: {\"choices\":[{\"delta\":{\"reasoning_content\":\"hidden\"}}]}\ndata: [DONE]").byteInputStream()
    assertEquals(StreamUpdate.Done, SseReader(reader).next())
  }
  @Test(expected = AiFailure::class)
  fun refusesTruncatedCompletion(){
    val raw="""
      data: {"choices":[{"delta":{"content":"partial"},"finish_reason":"length"}]}
      data: [DONE]
    """.trimIndent()
    val reader=SseReader(raw.byteInputStream());assertEquals(StreamUpdate.Delta("partial"),reader.next());reader.next()
  }
  @Test fun acceptsExplicitStop(){
    val raw="""
      data: {"choices":[{"delta":{},"finish_reason":"stop"}]}
      data: [DONE]
    """.trimIndent()
    assertEquals(StreamUpdate.Done,SseReader(raw.byteInputStream()).next())
  }
  @Test(expected = IllegalArgumentException::class)
  fun rejectsHugeLine() { SseReader(("data: " + "a".repeat(128_001)).byteInputStream()).next() }
}
