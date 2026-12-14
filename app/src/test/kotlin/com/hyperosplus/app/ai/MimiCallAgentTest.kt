package com.hyperosplus.app.ai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MimiCallAgentTest{
  @Test fun functionSchemaAndOutputMatchProviderProtocol(){
    val tool=MimiCallAgent.tools().getJSONObject(0)
    assertEquals("function",tool.getString("type"))
    assertEquals(MimiCallAgent.NAME,tool.getJSONObject("function").getString("name"))
    assertFalse(tool.has("name"))
    assertEquals("question",tool.getJSONObject("function").getJSONObject("parameters").getJSONArray("required").getString(0))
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
  @Test fun statusToolDoesNotStartNewWorkOrExposeDraft(){
    val event=JSONObject().put("name",MimiCallAgent.STATUS).put("call_id","status_1").put("arguments","{}")
    assertTrue(MimiCallAgent.statusCall(event));assertNull(MimiCallAgent.question(event))
    val payload=MimiCallAgent.statusOutput(listOf(MimiCallWork("x","Tin AI","Đang tổng hợp","unverified draft",evidence="Sơ bộ từ nguồn công khai")),"")
    assertFalse(payload.contains("unverified draft"));assertTrue(payload.contains("Sơ bộ từ nguồn công khai"))
    event.put("arguments","{\"question\":\"x\"}");assertFalse(MimiCallAgent.statusCall(event))
  }
  @Test fun completedResponseRecoversToolArgumentsOnce(){
    val item=JSONObject().put("type","function_call").put("status","completed").put("call_id","a").put("name",MimiCallAgent.NAME).put("arguments",JSONObject().put("question","Tin tức AI").toString())
    val response=JSONObject().put("status","completed").put("output",org.json.JSONArray().put(item).put(item))
    assertEquals(listOf("Tin tức AI"),MimiCallAgent.completedCalls(response).map{MimiCallAgent.question(it)})
    response.put("status","failed");assertTrue(MimiCallAgent.completedCalls(response).isEmpty())
  }
  @Test fun newsRequiresPublicLookupAndProgressIsNotFabricated(){
    assertTrue(ContextualWeb.requiresPublic("tin tức công nghệ hôm nay mới nhất về AI"))
    assertFalse(ContextualWeb.requiresPublic("hôm nay tôi mệt"))
    assertEquals("Đang tìm kiếm thông tin.",MimiCallAgent.progress("Đang nghiên cứu web…"))
    assertEquals("Agent vẫn đang xử lý.",MimiCallAgent.progress(""))
    assertEquals("Đã hoàn tất một lượt tìm kiếm.",MimiCallAgent.progress("Đã tìm kiếm trên web."))
    assertEquals("Đã đọc xong một nguồn thông tin.",MimiCallAgent.progress("Đã đọc trang web."))
  }
}
