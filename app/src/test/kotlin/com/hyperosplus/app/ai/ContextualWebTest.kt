package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class ContextualWebTest{
  private val cfg=AiConfig(AiPolicy.DEFAULT_ENDPOINT,"fake-key-not-real","qwen4-max","qwen3-vl-plus","medium")
  @Test fun missingSearchComplaintUsesNonWebHistory(){
    val history=listOf(ChatTurn("Vé Vietjet Eco có bảo lưu được không","Bạn hãy hỏi hãng về phí."))
    val q="sao ko search web"
    assertTrue(ContextualWeb.requested(q))
    assertTrue(ContextualWeb.bareSearch(q))
    assertTrue(ContextualWeb.contextual(q,history))
    assertTrue(history.single().webQuery.isBlank())
    assertEquals("Chính sách bảo lưu vé Vietjet Eco",ContextualWeb.parse("{\"query\":\"Chính sách bảo lưu vé Vietjet Eco\"}"))
    assertNull(ContextualWeb.parse("{\"query\":\"search web\"}"))
  }
  @Test fun freshnessTakesPublicRouteButOrdinaryGraphStillWorks(){
    assertTrue(ContextualWeb.requiresPublic("Vé Vietjet hạng Eco có hủy đổi trả được ko"))
    assertEquals(AgentRoute.CHAT,UnifiedRouting.route(QueuedChat("test","Phân tích chi tiết chính sách bảo lưu vé Vietjet",cfg,true)))
    assertEquals(AgentRoute.GRAPH,UnifiedRouting.route(QueuedChat("test","So sánh chi tiết hai phương án",cfg,true)))
    assertEquals(AgentRoute.GRAPH,UnifiedRouting.route(QueuedChat("test","agent: so sánh chi tiết chính sách Vietjet",cfg,true)))
    assertFalse(ContextualWeb.requested("Không cần search web"))
    assertFalse(ContextualWeb.requested("Viết một bài thơ"))
    assertFalse(ContextualWeb.requested("Xin chào"))
  }
  @Test fun resolverRejectsPrivateOrMalformedQuery(){
    assertNull(ContextualWeb.parse("{\"query\":\"Kiểm tra tài liệu nội bộ\"}"))
    assertNull(ContextualWeb.parse("{\"query\":\"Mã đặt chỗ ABCDEF của tôi\"}"))
    assertNull(ContextualWeb.parse("{\"query\":null}"))
    assertTrue(runCatching{ContextualWeb.parse("{\"query\":\"public topic\"} trailing")}.isFailure)
  }
  @Test fun timeIsDeviceTimeNotModelGuess(){
    val now=java.time.ZonedDateTime.parse("2026-12-14T07:53:00+07:00[Asia/Ho_Chi_Minh]")
    val clock=ContextualWeb.clock(now)
    assertTrue(clock.contains("2026-12-14T07:53:00+07:00"))
    assertTrue(clock.contains("Asia/Ho_Chi_Minh"))
  }

  @Test fun localClockUsesZoneAcrossMidnightWithoutInferringLocation(){
    val zone=java.time.ZoneId.of("Asia/Ho_Chi_Minh")
    val before=java.time.Instant.parse("2026-12-14T16:59:00Z").atZone(zone)
    val after=before.plusMinutes(2)
    assertTrue(ContextualWeb.clock(before).contains("2026-12-14T23:59:00+07:00"))
    assertTrue(ContextualWeb.clock(after).contains("2026-12-15T00:01:00+07:00"))
    assertTrue(ContextualWeb.clock(after).contains("không xác nhận vị trí vật lý"))
  }

  @Test fun realTimeClockToolDoesNotAcceptLocationArguments(){
    val event=org.json.JSONObject().put("name",MimiCallAgent.CLOCK).put("call_id","clock-1").put("arguments","{}")
    assertTrue(MimiCallAgent.clockCall(event))
    event.put("arguments","{\"location\": true}")
    assertFalse(MimiCallAgent.clockCall(event))
    event.put("arguments","{} trailing")
    assertFalse(MimiCallAgent.clockCall(event))
  }
}
