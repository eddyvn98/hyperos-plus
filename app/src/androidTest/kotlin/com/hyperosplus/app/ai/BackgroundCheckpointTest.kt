package com.hyperosplus.app.ai

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackgroundCheckpointTest {
  @Test fun workingCheckpointPreservesRawHistoryAndPinnedMetadata()=runBlocking {
    val instrumentation=InstrumentationRegistry.getInstrumentation()
    val context=object:ContextWrapper(instrumentation.context){override fun getApplicationContext():Context=this}
    check(context.packageName!=instrumentation.targetContext.packageName)
    val store=AgentWebHistoryStore(context)
    val id=UUID.randomUUID().toString()
    val old=AgentWebConversation(id=id,title="Original",turns=listOf(ChatTurn("old question","old answer")))
    try{
      store.upsert(old)
      store.rename(id,"Renamed");store.setPinned(id,true)
      store.updateWorkingState(old.copy(activeUser="current",activeAnswer="partial",queued=listOf("follow-up")))
      val actual=checkNotNull(store.get(id))
      assertEquals(old.turns,actual.turns);assertEquals("Renamed",actual.title);assertTrue(actual.pinned)
      assertEquals("partial",actual.activeAnswer);assertEquals(listOf("follow-up"),actual.queued)
    }finally{store.remove(id);store.close()}
  }
}
