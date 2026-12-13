package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ProactivePolicyTest{
  private val now=1_800_000_000_000L
  private fun rule(kind:ProactiveKind=ProactiveKind.PAGE_CHANGE)=ProactiveRule(title="Test",kind=kind,
    url="https://example.com/",keyword=if(kind==ProactiveKind.KEYWORD)"cats" else "",
    intervalMinutes=15,maxRuns=3,nextAt=now)
  private fun page(text:String)=BrowserPage("https://example.com/","",text,emptyList(),false)
  @Test fun claimsConsumeAttemptAndSkipMissedIntervals(){
    val r=rule();assertNull(ProactivePolicy.claim(r,now-1))
    val claimed=checkNotNull(ProactivePolicy.claim(r,now))
    assertEquals(1,claimed.attempts)
    assertNull(ProactivePolicy.claim(claimed,now))
    val finished=checkNotNull(ProactivePolicy.finish(claimed,claimed.runId,now+120000,ProactivePolicy.page(r,page("a"))))
    assertEquals(now+120000+900000,finished.nextAt)
    assertNull(ProactivePolicy.finish(finished,claimed.runId,now,null))
    assertEquals(finished,ProactivePolicy.decode(ProactivePolicy.encode(finished)))
  }
  @Test fun changeAndKeywordOnlyAlertOnTransition(){
    val r=rule();val first=ProactivePolicy.page(r,page("a"))
    assertFalse(first.alert)
    assertFalse(ProactivePolicy.page(r.copy(baseline=first.baseline),page("a")).alert)
    assertTrue(ProactivePolicy.page(r.copy(baseline=first.baseline),page("b")).alert)
    val k=rule(ProactiveKind.KEYWORD)
    assertTrue(ProactivePolicy.page(k,page("CATS")).alert)
    assertFalse(ProactivePolicy.page(k.copy(lastMatch=true),page("cats")).alert)
    assertFalse(ProactivePolicy.page(k.copy(lastMatch=true),page("dogs")).alert)
  }
  @Test fun interruptedRunNeverAutoReplays(){
    val claim=checkNotNull(ProactivePolicy.claim(rule(),now))
    val stale=ProactivePolicy.stale(claim,now+ProactivePolicy.STALE_MS)
    assertEquals(ProactivePhase.UNCERTAIN,stale.phase)
    assertEquals(1,stale.attempts);assertNull(ProactivePolicy.claim(stale,now+ProactivePolicy.STALE_MS))
    val paused=ProactivePolicy.pause(claim,now+1)
    assertNull(ProactivePolicy.finish(paused,claim.runId,now+2,ProactiveOutcome("late",true)))
    assertNotNull(ProactivePolicy.resume(stale,now+ProactivePolicy.STALE_MS))
  }
  @Test fun rejectsUnapprovedTargetsAndInvalidBudgets(){
    val r=rule()
    assertTrue(runCatching{ProactivePolicy.validate(r.copy(url="http://example.com/"))}.isFailure)
    assertTrue(runCatching{ProactivePolicy.validate(r.copy(url="https://example.com/?token=x"))}.isFailure)
    assertTrue(runCatching{ProactivePolicy.validate(r.copy(intervalMinutes=1))}.isFailure)
    assertTrue(runCatching{ProactivePolicy.validate(r.copy(maxRuns=0))}.isFailure)
  }
}
