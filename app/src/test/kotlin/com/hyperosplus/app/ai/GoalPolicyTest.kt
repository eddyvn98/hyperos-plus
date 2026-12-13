package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class GoalPolicyTest{
  private val now=1_800_000_000_000L
  private val binding="a".repeat(64)
  private fun goal(engine:GoalEngine=GoalEngine.ANALYZE)=GoalRecord(
    objective="Phân tích dữ liệu mẫu",binding=binding,model="qwen4-max",web=false,maxAttempts=4,
    steps=listOf(GoalStep("a",engine,"Thu thập dữ liệu",emptyList()),
      GoalStep("b",GoalEngine.REVIEW,"Tổng hợp",listOf("a"))),updated=now)
  @Test fun dependencyAndAtomicClaim(){
    val g=goal();GoalPolicy.validate(g)
    assertEquals("a",GoalPolicy.next(g)?.id)
    val a=checkNotNull(GoalPolicy.claim(g,now))
    assertNull(GoalPolicy.claim(a,now))
    val run=a.steps.first().runId
    val b=checkNotNull(GoalPolicy.finish(a,run,"first",true,now+1))
    assertEquals("b",GoalPolicy.next(b)?.id)
    assertTrue(GoalPolicy.context(b,b.steps.last()).contains("first"))
    assertNull(GoalPolicy.finish(b,run,"late",true,now+2))
    assertEquals(b,GoalPolicy.decode(GoalPolicy.encode(b)))
  }
  @Test fun waitingHandoffRequiresUserData(){
    val g=checkNotNull(GoalPolicy.claim(goal(GoalEngine.MCP),now))
    assertEquals(GoalStepPhase.WAITING,g.steps.first().phase)
    assertNull(GoalPolicy.next(g))
    assertNull(GoalPolicy.supply(g,"b","not approved",now))
    val n=checkNotNull(GoalPolicy.supply(g,"a","sample",now+1))
    assertTrue(n.steps.first().result.contains("chưa xác minh"))
    assertEquals("b",GoalPolicy.next(n)?.id)
  }
  @Test fun interruptionPreservesCheckpointAndNeedsExplicitResume(){
    val g=checkNotNull(GoalPolicy.claim(goal(GoalEngine.GRAPH),now))
    val saved=g.copy(steps=g.steps.map{if(it.id=="a")it.copy(checkpoint="saved")else it})
    val n=GoalPolicy.stale(saved,now+GoalPolicy.STALE)
    assertTrue(n.paused);assertNull(GoalPolicy.next(n))
    assertEquals("saved",n.steps.first().checkpoint)
    val resumed=checkNotNull(GoalPolicy.resume(n,now+GoalPolicy.STALE+1))
    val next=checkNotNull(GoalPolicy.claim(resumed,now+GoalPolicy.STALE+2))
    assertEquals(2,next.attempts);assertNotEquals(g.steps.first().runId,next.steps.first().runId)
  }
  @Test fun rejectsCycleAndInventedUrl(){
    val g=goal()
    assertTrue(runCatching{GoalPolicy.validate(g.copy(steps=listOf(g.steps[0].copy(dependencies=listOf("b")),g.steps[1])))}.isFailure)
    assertTrue(runCatching{GoalPolicy.validate(g.copy(web=true,steps=listOf(g.steps[0].copy(engine=GoalEngine.PAGE,arg="https://example.com/"),g.steps[1])))}.isFailure)
    val permitted=g.copy(objective="Đọc https://example.com/FileABC",web=true,steps=listOf(g.steps[0].copy(engine=GoalEngine.PAGE,arg="https://example.com/FileABC"),g.steps[1]))
    GoalPolicy.validate(permitted)
  }
  @Test fun failedStepCanUseReviewedAlternative(){
    val g=checkNotNull(GoalPolicy.claim(goal(),now))
    val blocked=checkNotNull(GoalPolicy.finish(g,g.steps.first().runId,"error",false,now+1))
    val next=checkNotNull(GoalPolicy.supply(blocked,"a","alternative evidence",now+2))
    assertFalse(next.paused);assertEquals("b",GoalPolicy.next(next)?.id)
    assertTrue(next.steps.first().result.contains("alternative evidence"))
  }
  @Test fun strictPlanAndFinalReview(){
    val raw="""{"steps":[{"id":"a","engine":"ANALYZE","instruction":"test","dependencies":[],"arg":""},{"id":"b","engine":"REVIEW","instruction":"review","dependencies":["a"],"arg":""}]}"""
    assertEquals(2,GoalPolicy.parsePlan(raw,"Test objective",false,binding,"qwen4-max").steps.size)
    assertTrue(runCatching{GoalPolicy.parsePlan(raw.replace("\"REVIEW\"","\"ANALYZE\""),"Test",false,binding,"qwen4-max")}.isFailure)
    assertTrue(runCatching{GoalPolicy.parsePlan(raw+" garbage","Test",false,binding,"qwen4-max")}.isFailure)
  }
}
