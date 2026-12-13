package com.hyperosplus.app.ai

import androidx.test.core.app.ApplicationProvider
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
  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

  @Before @After fun clean() {
    context.deleteFile("agentweb_history.json")
    context.deleteFile("agentweb_history.json.bak")
    context.deleteDatabase("agent_sessions.db")
  }

  @Test fun crudSurvivesNewStoreInstance() = runBlocking {
    val id = "synthetic-store-test"
    val store = AgentWebHistoryStore(context)
    store.upsert(AgentWebConversation(id = id, title = "Synthetic", draft = "draft",
      turns = listOf(ChatTurn("question", "answer"))))

    val reloaded = AgentWebHistoryStore(context).load().single()
    assertEquals(id, reloaded.id)
    assertEquals("draft", reloaded.draft)
    assertEquals("answer", reloaded.turns.single().assistant)

    store.rename(id, "Renamed")
    store.setPinned(id, true)
    val updated = AgentWebHistoryStore(context).load().single()
    assertEquals("Renamed", updated.title)
    assertTrue(updated.pinned && updated.titleLocked)

    store.remove(id)
    assertTrue(AgentWebHistoryStore(context).load().isEmpty())
  }
}
