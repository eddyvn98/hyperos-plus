package com.hyperosplus.app.ai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MimiCallAgentTest{
  @Test fun functionSchemaAndOutputMatchProviderProtocol(){
    val tool=MimiCallAgent.tools().getJSONObject(0)
    assertEquals("function",tool.getString("type"))
    assertEquals(MimiCallAgent.NAME,tool.getString("name"))
    assertTrue(MimiLiveCall.session("Mimi","qwen3.5-omni-flash-realtime").has("tools"))
    val event=JSONObject().put("name",MimiCallAgent.NAME).put("call_id","call_1").put("arguments",JSONObject().put("question","Tin tức công nghệ hôm nay mới nhất về AI").toString())
    assertEquals("Tin tức công nghệ hôm nay mới nhất về AI",MimiCallAgent.question(event))
    val result=MimiCallAgent.output("call_1","Kết quả")
    assertEquals("conversation.item.create",result.getString("type"))
    assertEquals("function_call_output",result.getJSONObject("item").getString("type"))
    assertEquals("call_1",result.getJSONObject("item").getString("call_id"))
    event.put("arguments",JSONObject().put("question",7).toString())
    assertNull(MimiCallAgent.question(event))
  }
  @Test fun newsRequiresPublicLookupAndProgressIsNotFabricated(){
    assertTrue(ContextualWeb.requiresPublic("tin tức công nghệ hôm nay mới nhất về AI"))
    assertFalse(ContextualWeb.requiresPublic("hôm nay tôi mệt"))
    assertEquals("Đang tìm kiếm thông tin.",MimiCallAgent.progress("Đang nghiên cứu web…"))
    assertEquals("Agent vẫn đang xử lý.",MimiCallAgent.progress(""))
  }
}
