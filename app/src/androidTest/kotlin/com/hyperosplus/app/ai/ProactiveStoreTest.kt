package com.hyperosplus.app.ai

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProactiveStoreTest{
  private val context=IsolatedTestContext(InstrumentationRegistry.getInstrumentation().targetContext)
  @Before @After fun clean(){context.clean()}
  @Test fun claimPersistsAndLateResultCannotOverwritePause(){
    val now=1_800_000_000_000L
    val r=ProactiveRule(title="synthetic",kind=ProactiveKind.PAGE_CHANGE,url="https://example.com/",intervalMinutes=15,maxRuns=3,nextAt=now)
    val claimed=ProactiveStore(context).use{db->db.add(r);checkNotNull(db.claim(now))}
    ProactiveStore(context).use{db->
      assertEquals(claimed,db.list().single());assertNull(db.claim(now+1))
      assertTrue(db.change(r.id,"pause",now+2))
      assertFalse(db.finish(r.id,claimed.runId,now+3,ProactiveOutcome("late",true)))
      assertTrue(db.change(r.id,"resume",now+4))
      val next=checkNotNull(db.claim(now+4));assertEquals(2,next.attempts);assertNotEquals(claimed.runId,next.runId)
      assertTrue(db.finish(r.id,next.runId,now+5,ProactiveOutcome("ok",true)))
      assertTrue(db.list().single().pendingAlert.isNotEmpty())
      db.clearAlert(r.id,next.runId);assertTrue(db.list().single().pendingAlert.isEmpty())
      assertTrue(db.change(r.id,"delete",now+6));assertTrue(db.list().isEmpty())
    }
  }
}
