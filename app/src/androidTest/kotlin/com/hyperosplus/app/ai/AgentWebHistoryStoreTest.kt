package com.hyperosplus.app.ai

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentWebHistoryStoreTest {
  private val instrumentation=InstrumentationRegistry.getInstrumentation()
  private val context=IsolatedTestContext(instrumentation.targetContext)

  @Before @After fun clean() { context.clean() }

  @Test fun recallAcrossSessionsAndDeletion() = runBlocking {
    val store=AgentWebHistoryStore(context)
    store.upsert(AgentWebConversation(id="a",title="Morphe setup",turns=listOf(ChatTurn("Morphe cổng 19374","Đã ghi nhận"))))
    store.upsert(AgentWebConversation(id="b",title="Current",turns=listOf(ChatTurn("Morphe cổng 99999","Current only"))))
    val hit=store.recall("b","Tìm lại Morphe cổng",emptyList())
    assertTrue(hit.contains("19374"));assertTrue(!hit.contains("99999"))
    store.remove("a")
    assertTrue(store.recall("b","Tìm lại Morphe cổng",emptyList()).isBlank())
    store.close()
  }

  @Test fun crudSurvivesNewStoreInstance() = runBlocking {
    val id = "synthetic-store-test"
    val store = AgentWebHistoryStore(context)
    store.upsert(AgentWebConversation(id = id, title = "Synthetic", draft = "draft",
      turns = listOf(ChatTurn("question", "answer"))))

    val reloaded = AgentWebHistoryStore(context).let{reader->try{reader.load().single()}finally{reader.close()}}
    assertEquals(id, reloaded.id)
    assertEquals("draft", reloaded.draft)
    assertEquals("answer", reloaded.turns.single().assistant)

    store.rename(id, "Renamed")
    store.setPinned(id, true)
    val updated = AgentWebHistoryStore(context).let{reader->try{reader.load().single()}finally{reader.close()}}
    assertEquals("Renamed", updated.title)
    assertTrue(updated.pinned && updated.titleLocked)

    store.remove(id)
    assertTrue(store.load().isEmpty());store.close()
  }
  @Test fun startupReturnsFullHistoryAndNeverWrites()=runBlocking{
    val store=AgentWebHistoryStore(context)
    try{
      val first=AgentWebConversation(id="startup-first",title="First",updatedAt=10,turns=listOf(ChatTurn("first question","first answer")))
      val recent=AgentWebConversation(id="startup-recent",title="Recent",updatedAt=20,turns=listOf(ChatTurn("recent question","recent answer")))
      store.upsert(first);store.upsert(recent)
      assertEquals(first.turns,store.startup(first.id,false,true).active.turns)
      assertEquals(recent.id,store.startup(null,false,true).active.id)
      assertTrue(store.startup(null,true,true).active.turns.isEmpty())
      assertTrue(store.startup(null,false,false).active.turns.isEmpty())
      assertEquals(2,store.load().size)
    }finally{store.close()}
  }

  @Test fun failedStartupCanRetryWithoutDeletingStoredHistory()=runBlocking{
    val store=AgentWebHistoryStore(context)
    val id="retry-session"
    try{
      store.upsert(AgentWebConversation(id=id,turns=listOf(ChatTurn("saved","answer"))))
    }finally{store.close()}
    // Inject a transient read failure before opening the store, not database corruption.
    var fail=true
    suspend fun attempt():AgentWebHistoryStore.Startup{
      if(fail)throw IllegalStateException("Synthetic startup failure")
      val reader=AgentWebHistoryStore(context)
      return try{reader.startup(id,false,true)}finally{reader.close()}
    }
    assertTrue(runCatching{attempt()}.isFailure)
    fail=false
    assertEquals(listOf(ChatTurn("saved","answer")),attempt().active.turns)
  }
}
