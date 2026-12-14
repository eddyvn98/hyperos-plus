package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class ContinuousTimelineTest{
  @Test fun uniqueOwnersAndStableMerge(){
    val first=ContinuousTimeline.owner()
    val second=ContinuousTimeline.owner()
    assertNotEquals(first,second)
    assertTrue(ContinuousTimeline.time(second,0)>ContinuousTimeline.time(first,0))
    val pending=TimelineRow(first,0,"question","",at=10,complete=false)
    val done=pending.copy(answer="answer",complete=true)
    val another=TimelineRow(second,0,"other","done",at=20)
    assertEquals(listOf(done,another),ContinuousTimeline.merge(listOf(pending,another),listOf(done)))
  }
  @Test fun distinctTasksRemainIndependentAndStrongReferenceLinks(){
    val android=ContinuousTimeline.owner()
    val travel=ContinuousTimeline.owner()
    val active=listOf(android to "Triển khai U46 nâng cấp Android",travel to "Tìm vé máy bay Hà Nội")
    assertNull(ContinuousTimeline.parent("So sánh Qwen và Kimi",active))
    assertEquals(android,ContinuousTimeline.parent("U46 nhớ bổ sung bộ nhớ",active))
    assertEquals(travel,ContinuousTimeline.parent("search web",active,travel))
    assertNull(ContinuousTimeline.parent("search web",active))
  }
  @Test fun parentContextMostRecentAndIncompleteNeverEvidence(){
    val rows=listOf(TimelineRow("a",0,"Vé Vietjet Eco","Điều kiện bảo lưu",at=1),
      TimelineRow("b",0,"Android","Code result",at=3),
      TimelineRow("c",0,"Pending","Partial",at=4,complete=false))
    val context=ContinuousTimeline.contextual(rows,"Còn phí khác không","a")
    assertEquals("Vé Vietjet Eco",context.last().user)
    assertFalse(context.any{it.assistant=="Partial"})
  }
  @Test fun wideContextAndAdaptiveAdmission(){
    assertTrue(ModelCapabilities.contextBytes("qwen4-max",false,"high")>=1_200_000)
    assertEquals(48_000,ModelCapabilities.contextBytes("unknown",true))
    assertEquals(1,AdaptiveAdmission.capacity(100L*1024*1024,true,8))
    assertEquals(4,AdaptiveAdmission.capacity(250L*1024*1024,false,8))
    assertEquals(3,AdaptiveAdmission.longCapacity(4))
  }
}
