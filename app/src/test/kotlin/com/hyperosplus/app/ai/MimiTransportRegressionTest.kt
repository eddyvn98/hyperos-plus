package com.hyperosplus.app.ai

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

/** Local loopback only; no API key, provider account or real device actions. */
class MimiTransportRegressionTest {
  @Test fun fragmentedStreamingResponseReturnsToolErrorsToAgent() {
    val events = """
      data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_bad","type":"function","function":{"name":"set_alarm","arguments":"{\"in_minutes\":0}"}}]}}]}
      data: {"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call_ok","type":"function","function":{"name":"draft_email","arguments":"{\"to\":\"recipient@example.com\",\"subject\":\"Test\","}}]}}]}
      data: {"choices":[{"delta":{"tool_calls":[{"index":1,"function":{"arguments":"\"body\":\"Synthetic draft\"}"}}]}}]}
      data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}]}
      data: [DONE]
    """.trimIndent() + "\n"
    MockWebServer().use { server ->
      server.enqueue(MockResponse().setHeader("Content-Type","text/event-stream").setChunkedBody(events, 7))
      server.start()
      OkHttpClient().newCall(Request.Builder().url(server.url("/stream")).build()).execute().use { response ->
        assertTrue(response.isSuccessful)
        val reader = SseReader(checkNotNull(response.body).byteStream(), allowTools=true)
        assertEquals(StreamUpdate.Done,reader.next())
        val choice = checkNotNull(reader.completedToolChoice())
        val actions = DashScopeClient.parsePhoneToolCalls(choice,recoverInvalid=true)
        assertEquals(2,actions.size)
        assertTrue(actions.first() is PhoneAction.InvalidTool)
        assertEquals(PhoneAction.DraftEmail("recipient@example.com","Test","Synthetic draft"),actions.last())
        val batch = PhoneToolBatch(choice.getJSONObject("message"),actions)
        assertEquals("call_bad",batch.resultMessage(0,org.json.JSONObject().put("status","invalid_arguments")).getString("tool_call_id"))
      }
      assertEquals("/stream",server.takeRequest().path)
    }
  }

  @Test fun truncatedTransportNeverProducesExecutableTool() {
    val partial = """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c","function":{"name":"set_timer","arguments":"{\"seconds\":300}"}}]}}]}""" + "\n"
    MockWebServer().use { server ->
      server.enqueue(MockResponse().setHeader("Content-Type","text/event-stream").setChunkedBody(partial, 5))
      server.start()
      OkHttpClient().newCall(Request.Builder().url(server.url("/stream")).build()).execute().use { response ->
        val reader = SseReader(checkNotNull(response.body).byteStream(),allowTools=true)
        assertNull(reader.next())
        assertNull(reader.completedToolChoice())
      }
    }
  }
}
