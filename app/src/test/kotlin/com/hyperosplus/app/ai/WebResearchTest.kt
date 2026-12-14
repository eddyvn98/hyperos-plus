package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test

class WebResearchTest {
  @Test fun partialEvidenceRequiresCompletedToolAndCitedCompletedMessage(){
    val p=WebResponseParser()
    val message="""{"type":"response.output_item.done","item":{"type":"message","status":"completed","content":[{"type":"output_text","text":"Một mô hình AI mới vừa được công bố công khai.","annotations":[{"type":"url_citation","url":"https://example.com/news"}]}]}}"""
    assertTrue(p.accept(message).isEmpty())
    p.accept("""{"type":"response.web_search_call.completed"}""")
    assertTrue(p.accept(message.replace("completed","in_progress")).isEmpty())
    val update=p.accept(message).single() as WebUpdate.Status
    assertEquals(listOf("https://example.com/news"),update.evidence?.sources)
    assertEquals("Một mô hình AI mới vừa được công bố công khai.",update.evidence?.text)
    assertTrue(p.accept(message.replace("url_citation","other")).isEmpty())
  }
  @Test fun routingAndPrivateData() {
    assertTrue(WebResearchPolicy.requested("Tìm giá vé Hà Nội hôm nay"))
    assertTrue(WebResearchPolicy.requested("https://example.com/docs"))
    assertFalse(WebResearchPolicy.requested("Viết một bài thơ"))
    assertFalse(WebResearchPolicy.allowed("Tìm API key sk-example123"))
    assertFalse(WebResearchPolicy.allowed("Kiểm tra tài liệu nội bộ"))
    assertFalse(WebResearchPolicy.allowed("Tìm a@example.com"))
    assertTrue(WebResearchPolicy.allowed("Tìm các điểm tham quan Hà Nội"))
  }
  @Test fun requestIncludesBothToolsAndDoesNotStore() {
    val body=WebResearchPolicy.request(AiConfig(AiPolicy.DEFAULT_ENDPOINT,"fake-key-not-real","qwen4-max","qwen3-vl-plus","high"),"Tìm Hà Nội")
    assertFalse(body.getBoolean("store"))
    assertEquals("web_search",body.getJSONArray("tools").getJSONObject(0).getString("type"))
    assertEquals("web_extractor",body.getJSONArray("tools").getJSONObject(1).getString("type"))
    assertEquals(2,body.getJSONArray("input").length())
    assertFalse(body.has("previous_response_id"))
  }
  @Test fun streamUsesOnlyStructuredSourcesAndUsage() {
    val p=WebResponseParser()
    assertEquals(listOf(WebUpdate.Status("Đang tìm kiếm trên web…")),p.accept("""{"type":"response.web_search_call.in_progress"}"""))
    p.accept("""{"type":"response.output_item.done","item":{"type":"web_search_call","status":"completed","action":{"sources":[{"url":"https://example.com/"},{"url":"javascript:alert(1)"}]}}}""")
    p.accept("""{"type":"response.output_item.done","item":{"type":"web_extractor_call","status":"completed","urls":["https://example.com/docs"]}}""")
    assertEquals(listOf(WebUpdate.Status("Đang tổng hợp kết quả…"),WebUpdate.Text("Kết quả")),p.accept("""{"type":"response.output_text.delta","delta":"Kết quả"}"""))
    assertEquals(listOf(WebUpdate.Finished(42,true,true,listOf("https://example.com/","https://example.com/docs"))),
      p.accept("""{"type":"response.completed","response":{"status":"completed","usage":{"total_tokens":42}}}"""))
  }
  @Test fun noToolUseIsNotResearch() {
    val p=WebResponseParser()
    assertEquals(listOf(WebUpdate.Finished(null,false,false,emptyList())),p.accept("""{"type":"response.completed","response":{"status":"completed"}}"""))
  }
  @Test fun sseEventFraming() {
    val r=WebEventReader("event: response.output_text.delta\n:comment\ndata: {\"type\":\"response.output_text.delta\",\n data: ignored\ndata: \"delta\":\"ok\"}\n\n".byteInputStream())
    assertEquals(listOf(WebUpdate.Text("ok")),WebResponseParser().accept(requireNotNull(r.next())))
    assertNull(r.next())
  }
  @Test fun sourceUrlsRejectCredentialsAndUnsafeSchemes() {
    assertNull(WebResearchPolicy.sourceUrl("https://user:pass@example.com/"))
    assertNull(WebResearchPolicy.sourceUrl("file:///etc/passwd"))
    assertNull(WebResearchPolicy.sourceUrl("https://127.0.0.1/"))
    assertEquals("https://example.com/docs",WebResearchPolicy.sourceUrl("https://example.com/docs"))
  }
  @Test fun forcedSearchUsesSingleRequiredTool(){
    val cfg=AiConfig(AiPolicy.DEFAULT_ENDPOINT,"fake-key-not-real","qwen4-max","qwen3-vl-plus","medium")
    val body=WebResearchPolicy.request(cfg,"Chính sách đổi vé Vietjet Eco",true)
    assertEquals("required",body.getString("tool_choice"))
    assertEquals(1,body.getJSONArray("tools").length())
    assertEquals("web_search",body.getJSONArray("tools").getJSONObject(0).getString("type"))
    val normal=WebResearchPolicy.request(cfg,"Tìm Hà Nội")
    assertEquals("auto",normal.getString("tool_choice"))
  }
  @Test fun completedSearchEventIsRecognized(){
    val p=WebResponseParser()
    p.accept("{\"type\":\"response.web_search_call.completed\"}")
    val finished=p.accept("{\"type\":\"response.completed\",\"response\":{\"status\":\"completed\"}}")
    assertEquals(listOf(WebUpdate.Finished(null,true,false,emptyList())),finished)
  }
}
