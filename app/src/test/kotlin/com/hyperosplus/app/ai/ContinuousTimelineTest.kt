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
  @Test fun completionOrderAndStableReplyReference(){
    val slow=TimelineRow("slow",0,"A","A result",at=100,answeredAt=500)
    val fast=TimelineRow("fast",0,"B","B result",at=200,answeredAt=300)
    val messages=ContinuousTimeline.messages(listOf(slow,fast))
    assertEquals(listOf("slow:0:user","fast:0:user","fast:0:reply","slow:0:reply"),messages.map{it.key})
    assertFalse(messages[2].showReference)
    assertTrue(messages[3].showReference)
    val stale=slow.copy(answer="",complete=false,answeredAt=0)
    assertEquals(slow,ContinuousTimeline.merge(listOf(slow),listOf(stale)).single())
  }
  @Test fun onlyModifiersAreSteeringAndFragmentsFindTravelAmongOtherJobs(){
    val now=100_000L
    val android="mimi_run_99000_android"
    val travel="mimi_run_99500_travel"
    val candidates=listOf(android to "Triển khai U46 Android",travel to "Tìm vé máy bay Hà Nội")
    assertTrue(ContinuousTimeline.isSteering("U46 nhớ bổ sung bộ nhớ"))
    assertFalse(ContinuousTimeline.isSteering("Tìm thêm thông tin Qwen"))
    assertFalse(ContinuousTimeline.isSteering("Bổ sung cái gì?"))
    assertEquals(travel,ContinuousTimeline.parent("Hai người",candidates,now=now))
    assertNull(ContinuousTimeline.parent("Hai người",candidates,now=now+61_000))
    // Monotonic accepted owner can be a few milliseconds ahead of wall clock.
    assertEquals(travel,ContinuousTimeline.parent("Hai người",candidates,now=99_499L))
  }
  @Test fun explicitAncestorIsRetainedEvenWithoutMatchingTerms(){
    val rows=listOf(TimelineRow("root",0,"Vé Vietjet Eco","Bảo lưu",at=1),
      TimelineRow("parent",0,"Hai người","Đã hiểu",at=2),
      TimelineRow("other",0,"Android","Code",at=3))
    val context=ContinuousTimeline.contextual(rows,"Ưu tiên chuyến sáng","parent",setOf("root","parent"))
    assertTrue(context.any{it.user=="Vé Vietjet Eco"})
    assertEquals("Hai người",context.last().user)
  }
  @Test fun uiWindowKeepsContiguousBoundaryAndBoundsMemory(){
    val rows=List(500){i->TimelineRow("owner-"+i,0,"question","response",at=i.toLong())}
    val messages=ContinuousTimeline.messages(rows)
    assertEquals(messages.takeLast(240),MimiMessagePolicy.window(messages,true))
    assertEquals(messages.take(240),MimiMessagePolicy.window(messages,false))
    val huge=ContinuousTimeline.messages(List(40){i->TimelineRow("large-"+i,0,"q","x".repeat(500_000),at=i.toLong())})
    assertTrue(MimiMessagePolicy.window(huge,true).size<huge.size)
  }
  @Test fun exactMessageReferenceIncludesRoleAndPosition(){
    val row=TimelineRow("owner",7,"request","response")
    val events=ContinuousTimeline.messages(listOf(row))
    assertEquals(MimiMessageRef("owner",7,false),events.first().ref)
    assertEquals(MimiMessageRef("owner",7,true),events.last().ref)
    assertNotEquals(events.first().key,events.last().key)
    assertEquals("request",MimiMessageQuote(events.first().ref," request ").preview)
  }
  @Test fun contextUsesBudgetRatherThanFixedTurnCount(){
    val rows=List(120){i->TimelineRow("work-"+i,0,"question "+i,"answer "+i,at=i.toLong(),answeredAt=i.toLong())}
    val result=ContinuousTimeline.contextual(rows,"continue",budgetBytes=48_000)
    assertEquals(120,result.size)
    val late=TimelineRow("late",0,"old request","late answer",at=0,answeredAt=500)
    assertEquals("late answer",ContinuousTimeline.contextual(rows+late,"continue").last().assistant)
    assertFalse(ContextualWeb.bareSearch("search Qwen"))
    assertTrue(ContextualWeb.bareSearch("search web đi"))
  }
  @Test fun workEventsAreBoundedAndDeduplicated(){
    var events=emptyList<WorkEvent>()
    events=WorkActivity.add(events,"Start",1)
    events=WorkActivity.add(events,"Start",2)
    assertEquals(1,events.size)
    for(i in 1..60)events=WorkActivity.add(events,"Step "+i,i.toLong()+2)
    assertEquals(WorkActivity.LIMIT,events.size)
    assertEquals("Start",events.first().label)
    assertEquals(events,WorkActivity.decode(WorkActivity.encode(events)))
  }

  @Test fun detachedEmptyReplyDisappearsWithoutDeletingTheQuestion(){
    val waiting=TimelineRow(ContinuousTimeline.owner(),0,"old work","",at=10,complete=false)
    val bubbles=ContinuousTimeline.messages(listOf(waiting))
    assertEquals(listOf(false),ContinuousTimeline.chatMessages(bubbles,emptySet(),emptySet()).map{it.assistant})
    assertEquals(listOf(false,true),ContinuousTimeline.chatMessages(bubbles,setOf(waiting.owner),emptySet()).map{it.assistant})
    assertEquals(2,ContinuousTimeline.chatMessages(bubbles,emptySet(),setOf(waiting.owner)).size)
    val partial=ContinuousTimeline.messages(listOf(waiting.copy(answer="Bản dở")))
    assertEquals(2,ContinuousTimeline.chatMessages(partial,emptySet(),emptySet()).size)
  }

  @Test fun unexecutedPhoneJsonIsNotMistakenForSuccess(){
    val raw="""{"action":"remind","minutes":5,"label":"Báo thức"}"""
    assertEquals(PhoneReplyPresentation.NOT_EXECUTED,PhoneReplyPresentation.visible("Đặt báo thức 5 phút",raw))
    assertEquals(raw,PhoneReplyPresentation.visible("Cho ví dụ JSON",raw))
    assertEquals("Báo thức chưa tạo.",PhoneReplyPresentation.visible("Đặt báo thức", "Báo thức chưa tạo."))
    assertTrue(PhoneAction.Alarm(0,0,inMinutes=5).allowsDirectHandoff())
    assertTrue(PhoneAction.DraftEmail("a@example.invalid","Draft","Synthetic").allowsDirectHandoff())
    assertFalse(PhoneAction.ComputerUse("Open Gmail",listOf("Gmail")).allowsDirectHandoff())
  }
  @Test fun callOwnersAreDistinctFromWorkAndEvents(){
    val call=ContinuousTimeline.callOwner(123456L)
    assertTrue(ContinuousTimeline.isCall(call))
    assertFalse(ContinuousTimeline.isWork(call))
    assertFalse(ContinuousTimeline.isEvent(call))
    assertTrue(ContinuousTimeline.time(call,0L)>=123456L)
  }

  @Test fun ordinaryChatArchivesOldStoppedAndNoOpTurnsWithoutLosingSearchResults(){
    val at=60_000L
    val stopped=TimelineRow(ContinuousTimeline.owner(),0,"stopped","partial",at=at,complete=false)
    val failed=TimelineRow(ContinuousTimeline.owner(),0,"failed",PhoneReplyPresentation.NOT_EXECUTED,at=at,complete=true)
    val answer=TimelineRow(ContinuousTimeline.owner(),0,"real","real result",at=at,complete=true)
    val raw=ContinuousTimeline.messages(listOf(stopped,failed,answer))
    fun present(now:Long,active:Set<String> = emptySet(),archive:Boolean=true)=
      ContinuousTimeline.chatMessages(raw,active,emptySet(),archive,now).map{it.row.user}.toSet()
    assertEquals(setOf("real"),present(at+46_000))
    assertEquals(setOf("failed","real"),present(at+5_000))
    assertEquals(setOf("stopped","real"),present(at+46_000,setOf(stopped.owner)))
    assertEquals(setOf("stopped","failed","real"),present(at+46_000,archive=false))
  }
}
