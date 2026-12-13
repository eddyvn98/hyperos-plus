package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class UnifiedRoutingTest{
  private val cfg=AiConfig("https://dashscope-intl.aliyuncs.com/compatible-mode/v1","synthetic-key-123456","qwen4-max","qwen-vl-plus","medium")
  private fun request(q:String,web:Boolean=true)=QueuedChat("test",q,cfg,web)
  @Test fun naturalRoutesAndExplicitCommands(){
    assertEquals(AgentRoute.CHAT,UnifiedRouting.route(request("Xin chào")))
    assertEquals(AgentRoute.GRAPH,UnifiedRouting.route(request("So sánh chi tiết hai phương án")))
    assertEquals(AgentRoute.BROWSER,UnifiedRouting.route(request("Đọc https://example.com/")))
    assertEquals(AgentRoute.CHAT,UnifiedRouting.route(request("Đọc https://example.com/",false)))
    assertEquals(AgentRoute.SKILL,UnifiedRouting.route(request("kỹ năng phân tích: dữ liệu")))
    assertEquals(AgentRoute.ATTACHMENT,UnifiedRouting.route(request("So sánh chi tiết").copy(input="private attachment")))
  }
  @Test fun journalKeepsChosenRoute(){
    val r=request("So sánh chi tiết hai phương án")
    val checkpoint=TaskCheckpoint.of("chat",r,"running")
    assertEquals("graph",checkpoint.kind)
    assertEquals(AgentRoute.GRAPH,UnifiedRouting.route(checkNotNull(checkpoint.restore(cfg))))
    val legacy=checkpoint.copy(kind="chat")
    assertEquals(AgentRoute.CHAT,UnifiedRouting.route(checkNotNull(legacy.restore(cfg))))
  }
  @Test fun fastModelIsExplicitlyOptIn(){
    assertEquals(cfg,UnifiedRouting.config(cfg,"Xin chào",false))
    assertEquals("qwen3.8-flash",UnifiedRouting.config(cfg,"Xin chào",true).textModel)
    assertEquals(cfg,UnifiedRouting.config(cfg,"Nhớ lại dự án trước",true))
    assertEquals(cfg,UnifiedRouting.config(cfg,"So sánh chi tiết",true))
    val high=cfg.copy(effort="max")
    assertEquals(high,UnifiedRouting.config(high,"Xin chào",true))
  }
  @Test fun scheduleIsProposalOnly(){
    assertTrue(UnifiedRouting.scheduleSuggestion("Mỗi ngày tìm tin công nghệ"))
    assertTrue(UnifiedRouting.scheduleSuggestion("Theo dõi sản phẩm này và báo tôi"))
    assertFalse(UnifiedRouting.scheduleSuggestion("Mỗi ngày uống bao nhiêu nước?")) // informational question
  }
  @Test fun unicodeReadCommandPreservesUrlCase(){
    val url="https://example.com/FileABC.pdf?Code=AbC"
    assertEquals(url,UnifiedRouting.naturalPage("ĐỌC "+url)?.url)
    assertEquals(url,UnifiedRouting.naturalPage("Đọc "+url)?.url)
    assertEquals(url,UnifiedRouting.naturalPage("đọc "+url)?.url)
  }
}
