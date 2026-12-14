package com.hyperosplus.app.ai

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real SQLite close/reopen, synthetic data, no network or production DB. */
@RunWith(AndroidJUnit4::class)
class TaskJournalRecoveryTest{
  @Test fun checkpointsSurviveReopenAndOnlyCompletedTaskIsRetired()=runBlocking{
    val context=IsolatedTestContext(InstrumentationRegistry.getInstrumentation().targetContext)
    val owner="recovery-owner"
    val session=AgentWebConversation(id=owner,turns=listOf(ChatTurn("old","answer")))
    val browser=TaskCheckpoint("browser",owner,"browser agent: https://example.com/ summarize","browser-agent","running","qwen4-max",AiPolicy.endpoint(AiPolicy.DEFAULT_ENDPOINT).orEmpty(),true)
    val skill=TaskCheckpoint("skill",owner,"skill PLAN: synthetic","skill","running","qwen4-max",AiPolicy.endpoint(AiPolicy.DEFAULT_ENDPOINT).orEmpty(),false)
    val page=BrowserPage("https://example.com/","title","public text",listOf("next" to "https://example.com/next"),false)
    val state=BrowserAgent.State(listOf(page),null,true)
    val notes="synthetic skill draft"
    try{
      val writer=AgentWebHistoryStore(context)
      try{
        writer.saveRuntime(session,false,listOf(browser,skill),null)
        writer.checkpointBrowser(browser.id,owner,BrowserAgent.encode(state))
        writer.checkpointSkill(skill.id,owner,notes)
      }finally{writer.close()}
      val reader=AgentWebHistoryStore(context)
      try{
        assertEquals(setOf(browser.id,skill.id),reader.taskJournal().map{it.id}.toSet())
        assertEquals(state,BrowserAgent.decode(reader.browserNotes(browser.id,owner),"example.com"))
        assertEquals(notes,reader.skillNotes(skill.id,owner))
        val complete=session.copy(turns=session.turns+ChatTurn(browser.question,"final"))
        reader.saveRuntime(complete,false,listOf(skill.copy(stage="interrupted")),browser.id)
        assertEquals(listOf(skill.id),reader.taskJournal().map{it.id})
        assertEquals("",reader.browserNotes(browser.id,owner))
        assertEquals(notes,reader.skillNotes(skill.id,owner))
        assertEquals(complete.turns,reader.get(owner)?.turns)
      }finally{reader.close()}
    }finally{context.clean()}
  }

  @Test fun deletingInterruptedTimelineRequestPreservesCompletedTurns()=runBlocking{
    val context=IsolatedTestContext(InstrumentationRegistry.getInstrumentation().targetContext)
    val owner="interrupted-delete"
    val question="unfinished alarm"
    val turns=listOf(ChatTurn("old","answer"))
    val session=AgentWebConversation(id=owner,turns=turns,activeUser=question,activeAnswer="")
    val task=TaskCheckpoint("alarm",owner,question,"chat","interrupted","qwen4-max",AiPolicy.endpoint(AiPolicy.DEFAULT_ENDPOINT).orEmpty(),false)
    val store=AgentWebHistoryStore(context)
    try{
      store.saveRuntime(session,false,listOf(task),null)
      assertEquals(setOf(owner),store.redactMessages(listOf(MimiMessageRef(owner,1,false))))
      assertTrue(store.taskJournal().none{it.id==task.id})
      assertEquals(turns,store.get(owner)?.turns)
      assertEquals("",store.get(owner)?.activeUser)
    }finally{store.close();context.clean()}
  }
}
