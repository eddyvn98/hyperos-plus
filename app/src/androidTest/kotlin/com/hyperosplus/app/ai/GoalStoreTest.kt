package com.hyperosplus.app.ai

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GoalStoreTest{
  private val context=IsolatedTestContext(InstrumentationRegistry.getInstrumentation().targetContext)
  @Before @After fun clean(){context.clean()}
  @Test fun persistentClaimAndLateResultRejection(){
    val now=System.currentTimeMillis()
    val g=GoalRecord(objective="Synthetic goal",binding="a".repeat(64),model="qwen4-max",web=false,maxAttempts=4,
      steps=listOf(GoalStep("a",GoalEngine.ANALYZE,"Analyze",emptyList()),GoalStep("b",GoalEngine.REVIEW,"Review",listOf("a"))))
    val started=GoalStore(context).use{it.add(g);checkNotNull(it.claim(now))}
    GoalStore(context).use{db->
      assertEquals(started,db.list().single())
      val run=started.steps.first().runId
      assertNull(db.claim(now+1))
      assertTrue(db.change(g.id,"pause"))
      assertFalse(db.finish(g.id,run,"late",true,now+2))
      assertTrue(db.change(g.id,"resume"))
      val resumed=checkNotNull(db.claim(System.currentTimeMillis()))
      assertNotEquals(run,resumed.steps.first().runId)
      assertTrue(db.finish(g.id,resumed.steps.first().runId,"result",true,System.currentTimeMillis()))
      assertEquals("b",GoalPolicy.next(db.list().single())?.id)
      assertTrue(db.change(g.id,"delete"))
      assertTrue(db.list().isEmpty())
    }
  }
  @Test fun revisionIsAtomicAndSurvivesReopen(){
    val now=System.currentTimeMillis()
    val goal=GoalRecord(objective="Synthetic adaptive goal",binding="a".repeat(64),model="qwen4-max",web=false,maxAttempts=4,
      steps=listOf(GoalStep("a",GoalEngine.SKILL,"Analyze",emptyList(),"ANALYSIS"),GoalStep("b",GoalEngine.REVIEW,"Review",listOf("a"))),
      adaptive=true)
    val started=GoalStore(context).use{it.add(goal);checkNotNull(it.claim(now))}
    val run=started.steps.first().runId
    val alternative=GoalAlternative(GoalEngine.ANALYZE,"","Alternative")
    GoalStore(context).use{db->
      assertNotNull(db.repairCandidate(goal.id,run))
      assertTrue(db.repair(goal.id,run,alternative,"failed draft",now+1))
      assertFalse(db.finish(goal.id,run,"late",true,now+2))
    }
    GoalStore(context).use{db->
      val saved=db.list().single()
      assertEquals(1,saved.revisions.size)
      assertEquals(GoalEngine.ANALYZE,saved.steps.first().engine)
      val next=checkNotNull(db.claim(now+3))
      assertEquals(2,next.attempts)
      assertTrue(db.change(goal.id,"pause"))
      assertNull(db.repairCandidate(goal.id,next.steps.first().runId))
      assertFalse(db.repair(goal.id,next.steps.first().runId,alternative,"late",now+4))
    }
  }
}
