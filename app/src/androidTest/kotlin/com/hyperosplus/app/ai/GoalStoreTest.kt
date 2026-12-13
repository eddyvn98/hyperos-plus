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
}
