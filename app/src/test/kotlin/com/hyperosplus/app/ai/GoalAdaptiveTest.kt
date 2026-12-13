package com.hyperosplus.app.ai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GoalAdaptiveTest{
  private val now=1_800_000_000_000L
  private fun goal(engine:GoalEngine=GoalEngine.SKILL,arg:String="ANALYSIS",adaptive:Boolean=true,max:Int=5)=GoalRecord(
    objective="So sánh hai phương án",binding="a".repeat(64),model="qwen4-max",web=false,maxAttempts=max,
    steps=listOf(GoalStep("a",engine,"Phân tích dữ liệu",emptyList(),arg),
      GoalStep("b",GoalEngine.REVIEW,"Tổng hợp",listOf("a"))),updated=now,adaptive=adaptive)
  private fun claimed(g:GoalRecord)=checkNotNull(GoalPolicy.claim(g,now))
  private fun reviewReady(g:GoalRecord):GoalRecord{
    val a=claimed(g)
    val done=checkNotNull(GoalPolicy.finish(a,a.steps.first().runId,"evidence",true,now+1))
    return checkNotNull(GoalPolicy.claim(done,now+2))
  }
  @Test fun repairPreservesStepAndBudgetAndRejectsLoop(){
    val g=claimed(goal())
    val run=g.steps.first().runId
    val alternative=GoalAlternative(GoalEngine.ANALYZE,"","Dùng phân tích trực tiếp")
    val repaired=checkNotNull(GoalAdaptive.repair(g,run,alternative,"draft empty",now+1))
    assertEquals(g.objective,repaired.objective)
    assertEquals(g.maxAttempts,repaired.maxAttempts)
    assertEquals(g.attempts,repaired.attempts)
    assertEquals(g.steps[0].instruction,repaired.steps[0].instruction)
    assertEquals(g.steps[1],repaired.steps[1])
    assertEquals(GoalEngine.ANALYZE,repaired.steps[0].engine)
    assertEquals(GoalStepPhase.PENDING,repaired.steps[0].phase)
    assertEquals("draft empty",repaired.revisions.single().previous)
    assertNull(GoalAdaptive.repair(repaired,run,alternative,"late",now+2))
    val second=claimed(repaired)
    assertNull(GoalAdaptive.repair(second,second.steps[0].runId,GoalAlternative(GoalEngine.SKILL,"ANALYSIS","Repeat"),"empty",now+3))
    assertEquals(repaired,GoalPolicy.decode(GoalPolicy.encode(repaired)))
  }
  @Test fun excludesUnknownFailureAndCheckpointAndNoConsent(){
    val s=goal().steps.first()
    assertTrue(GoalAdaptive.definiteFailure(s,AiFailure("Kỹ năng chưa tạo được bản nháp.")))
    assertFalse(GoalAdaptive.definiteFailure(s,AiFailure("DashScope HTTP 429. Kiểm tra model, key hoặc quota.")))
    assertFalse(GoalAdaptive.definiteFailure(s,java.io.IOException("network")))
    val a=GoalAlternative(GoalEngine.ANALYZE,"","alternative")
    val disabled=claimed(goal(adaptive=false))
    assertNull(GoalAdaptive.repair(disabled,disabled.steps[0].runId,a,"failure",now))
    val limited=claimed(goal(max=2))
    assertNull(GoalAdaptive.repair(limited,limited.steps[0].runId,a,"failure",now))
    val g=claimed(goal())
    val saved=g.copy(steps=listOf(g.steps[0].copy(checkpoint="saved draft"),g.steps[1]))
    assertNull(GoalAdaptive.repair(saved,saved.steps[0].runId,a,"failure",now))
    assertNull(GoalAdaptive.repair(g,g.steps[0].runId,GoalAlternative(GoalEngine.MCP,"","escalate"),"failure",now))
  }
  @Test fun pageRepairOnlyApprovedAlternative(){
    val url="https://example.com/First"
    val second="https://example.com/Second"
    val g=claimed(goal(GoalEngine.PAGE,url).copy(objective="Đọc "+url+" hoặc "+second,web=true))
    val run=g.steps.first().runId
    assertNull(GoalAdaptive.repair(g,run,GoalAlternative(GoalEngine.PAGE,"https://other.com/","unknown"),"404",now))
    assertNull(GoalAdaptive.repair(g,run,GoalAlternative(GoalEngine.ANALYZE,"","invent evidence"),"404",now))
    assertNotNull(GoalAdaptive.repair(g,run,GoalAlternative(GoalEngine.PAGE,second,"approved mirror"),"404",now))
  }
  @Test fun reviewAddsBoundedFollowupAndPreservesEvidence(){
    val g=reviewReady(goal())
    val run=g.steps.last().runId
    val proposal=GoalReviewDecision("draft","missing comparison",
      GoalAlternative(GoalEngine.GRAPH,"","compare existing evidence"),"Compare the alternatives")
    val revised=checkNotNull(GoalAdaptive.review(g,run,proposal,now+3))
    assertEquals(g.steps.first(),revised.steps.first())
    assertEquals(3,revised.steps.size)
    assertEquals(listOf("a"),revised.steps[1].dependencies)
    assertEquals(listOf("a",revised.steps[1].id),revised.steps.last().dependencies)
    assertEquals(g.maxAttempts,revised.maxAttempts)
    assertEquals(g.attempts,revised.attempts)
    assertFalse(revised.complete)
    assertEquals("review",revised.revisions.single().kind)
    assertEquals(revised,GoalPolicy.decode(GoalPolicy.encode(revised)))
  }
  @Test fun unresolvedReviewKeepsCaveatAndNoNewPermission(){
    val g=reviewReady(goal(max=3))
    val proposal=GoalReviewDecision("x".repeat(6000),"missing data",
      GoalAlternative(GoalEngine.DEVICE,"","needs device"),"Open device")
    val done=checkNotNull(GoalAdaptive.review(g,g.steps.last().runId,proposal,now+3))
    assertTrue(done.complete)
    assertTrue(done.steps.last().result.contains("missing data"))
    assertTrue(done.steps.last().result.contains("Chưa thực hiện"))
    assertTrue(done.steps.last().result.length<=6000)
    assertEquals(2,done.steps.size)
  }
  @Test fun strictProposalParsingAndLegacyDefaults(){
    val stop="{\"stop\":true}"
    assertNull(GoalAdaptive.parseRepair(stop))
    val repair="{\"engine\":\"ANALYZE\",\"arg\":\"\",\"reason\":\"alternative\"}"
    assertEquals(GoalEngine.ANALYZE,GoalAdaptive.parseRepair(repair)?.engine)
    assertTrue(runCatching{GoalAdaptive.parseRepair(repair+" trailing")}.isFailure)
    val review="{\"summary\":\"result\",\"gap\":\"\",\"next\":null}"
    assertEquals("result",GoalAdaptive.parseReview(review).summary)
    val old=JSONObject(GoalPolicy.encode(goal()))
    old.remove("adaptive");old.remove("revisions")
    val decoded=GoalPolicy.decode(old.toString())
    assertFalse(decoded.adaptive);assertTrue(decoded.revisions.isEmpty())
  }
}
