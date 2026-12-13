package com.hyperosplus.app.ai

import android.content.Context
import android.content.ContextWrapper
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
  // Test APK storage only. Never delete a real user conversation database.
  private val instrumentation=InstrumentationRegistry.getInstrumentation()
  private val context=object:ContextWrapper(instrumentation.context){
    override fun getApplicationContext():Context=this
  }

  @Before @After fun clean() {
    check(context.packageName!=instrumentation.targetContext.packageName){"Refusing to touch production storage"}
    context.deleteFile("agentweb_history.json")
    context.deleteFile("agentweb_history.json.bak")
    context.deleteDatabase("agent_sessions.db")
  }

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
}
