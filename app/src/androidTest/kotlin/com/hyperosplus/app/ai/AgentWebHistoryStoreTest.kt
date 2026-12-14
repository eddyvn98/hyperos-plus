package com.hyperosplus.app.ai

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    assertTrue(hit.contains("19374"));assertTrue(hit.contains("99999"))
    store.remove("a")
    val after=store.recall("b","Tìm lại Morphe cổng",emptyList())
    assertTrue(!after.contains("19374"));assertTrue(after.contains("99999"))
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
  @Test fun interactiveStateSurvivesAndCascadesWithTurn()=runBlocking{
    val owner="ui-state";val key=InteractiveStateCodec.key(0,"block")
    val conversation=AgentWebConversation(id=owner,turns=listOf(ChatTurn("question","response")))
    val first=AgentWebHistoryStore(context)
    try{
      first.upsert(conversation)
      first.saveUiState(owner,0,key,mapOf("qty" to "7"))
      first.upsert(conversation.copy(draft="draft"))
      assertEquals(mapOf("qty" to "7"),first.uiState(owner,0,key))
    }finally{first.close()}
    val second=AgentWebHistoryStore(context)
    try{
      assertEquals(mapOf("qty" to "7"),second.uiState(owner,0,key))
      assertTrue(second.uiState("other",0,key).isEmpty())
      second.upsert(conversation.copy(turns=listOf(ChatTurn("question","replaced"))))
      assertTrue(second.uiState(owner,0,key).isEmpty())
      second.saveUiState(owner,0,key,mapOf("qty" to "2"))
      second.remove(owner)
      assertTrue(second.uiState(owner,0,key).isEmpty())
    }finally{second.close()}
  }
  @Test fun migrateV6KeepsHistoryAndTaskTable()=runBlocking{
    val owner="migration-six"
    val original=AgentWebConversation(id=owner,turns=listOf(ChatTurn("saved","answer")))
    val writer=AgentWebHistoryStore(context)
    try{writer.upsert(original)}finally{writer.close()}
    android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("agent_sessions.db").path,null,
      android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use{db->
      db.execSQL("DROP TABLE semantic_recall")
      db.execSQL("DROP TABLE interactive_state")
      db.version=6
    }
    val reader=AgentWebHistoryStore(context)
    try{
      assertEquals(original.turns,reader.get(owner)?.turns)
      assertTrue(reader.taskJournal().isEmpty())
      val key=InteractiveStateCodec.key(0,"form")
      reader.saveUiState(owner,0,key,mapOf("v" to "true"))
      assertEquals(mapOf("v" to "true"),reader.uiState(owner,0,key))
    }finally{reader.close()}
  }
  @Test fun migrateV7AndSemanticVectorsCascade()=runBlocking{
    val owner="semantic-old";val ns="synthetic"
    val original=AgentWebConversation(id=owner,title="Old project",turns=listOf(ChatTurn("Build a bicycle","Use a frame and wheels")))
    val writer=AgentWebHistoryStore(context)
    try{writer.upsert(original)}finally{writer.close()}
    android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("agent_sessions.db").path,null,
      android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use{db->
      db.execSQL("DROP TABLE semantic_recall");db.version=7
    }
    val reader=AgentWebHistoryStore(context)
    try{
      assertEquals(original.turns,reader.get(owner)?.turns)
      val candidate=reader.semanticCandidates(ns,"current").single()
      val vector="01".repeat(128)
      reader.saveSemantic(ns,listOf(candidate to vector)){true}
      assertTrue(reader.hasSemantic(ns,"current"))
      assertTrue(reader.hasSemantic(ns,owner))
      assertTrue(reader.semanticContext(ns,"current",vector,"cycle").contains("bicycle"))
      reader.upsert(original.copy(turns=listOf(ChatTurn("New question","New answer"))))
      assertFalse(reader.hasSemantic(ns,"current"))
      reader.saveSemantic(ns,listOf(candidate to vector)){true}
      assertFalse(reader.hasSemantic(ns,"current"))
      val fresh=reader.semanticCandidates(ns,"current").single()
      reader.saveSemantic(ns,listOf(fresh to vector)){false}
      assertFalse(reader.hasSemantic(ns,"current"))
      reader.saveSemantic(ns,listOf(fresh to vector)){true}
      reader.remove(owner)
      assertFalse(reader.hasSemantic(ns,"current"))
    }finally{reader.close()}
  }
  @Test fun continuousTimelinePagesPreservePhysicalOwnersAndReceipts()=runBlocking{
    val store=AgentWebHistoryStore(context)
    try{
      val a=AgentWebConversation(id="legacy-a",updatedAt=10,turns=listOf(ChatTurn("old question","old answer")))
      store.upsert(a)
      val owner=ContinuousTimeline.owner()
      val active=AgentWebConversation(id=owner,title="Mimi",activeUser="new question")
      val task=TaskCheckpoint("request",owner,"new question","chat","queued","qwen4-max",AiPolicy.DEFAULT_ENDPOINT,false)
      store.saveRuntime(active,false,listOf(task),null,a.id)
      val first=store.timelinePage(limit=1).single()
      assertEquals(owner,first.owner);assertTrue(!first.complete)
      assertEquals(a.id,store.parentFor(owner))
      assertEquals("new question",store.additions(a.id))
      val older=store.timelinePage(first,limit=1).single()
      assertEquals(a.id,older.owner)
      assertTrue(store.timelinePage(older,limit=1).isEmpty())
      val done=active.copy(turns=listOf(ChatTurn("new question","new answer")),activeAnswer="new answer")
      store.saveRuntime(done,false,emptyList(),"request")
      assertEquals(2,store.timelinePage().size)
      assertTrue(store.timelinePage().last().complete)
      assertEquals(1,store.timelinePage(query="old answer").size)
      assertTrue(store.additions(a.id).isBlank())
      val now=System.currentTimeMillis()
      store.appendSystemReport("report-x","Daily report","Result",now)
      store.appendSystemReport("report-x","Daily report","Result",now)
      assertEquals(3,store.timelinePage().size)
      assertEquals(a.turns,store.get(a.id)?.turns)
      store.clear()
      store.appendSystemReport("report-x","Daily report","Result",now)
      assertTrue(store.timelinePage().isEmpty())
    }finally{store.close()}
  }
  @Test fun continuousCompactionRetainsOriginalTurns()=runBlocking{
    val store=AgentWebHistoryStore(context)
    try{
      val turns=List(205){i->ChatTurn("Morphe topic "+i+" "+"a".repeat(2980),"Answer "+"b".repeat(2990))}
      store.upsert(AgentWebConversation(id="long-history",turns=turns))
      store.compactContinuous()
      assertEquals(205,store.get("long-history")?.turns?.size)
      assertTrue(store.continuousDigest("Morphe").contains("Morphe"))
      store.remove("long-history")
      assertTrue(store.continuousDigest("Morphe").isBlank())
    }finally{store.close()}
  }
  @Test fun steeringReceiptOnlyCommitsWithParentAnswerAndPreservesOrdinaryFollowup()=runBlocking{
    val store=AgentWebHistoryStore(context)
    try{
      val root=ContinuousTimeline.owner()
      val parent=AgentWebConversation(id=root,activeUser="U46")
      val task=TaskCheckpoint("parent-task",root,"U46","graph","running","qwen4-max",AiPolicy.DEFAULT_ENDPOINT,false)
      store.saveRuntime(parent,false,listOf(task),null)
      val child=ContinuousTimeline.owner()
      val childTask=TaskCheckpoint("steer-task",child,"Nhớ bộ nhớ","chat","queued","qwen4-max",AiPolicy.DEFAULT_ENDPOINT,false)
      store.saveRuntime(AgentWebConversation(id=child,activeUser=childTask.question),false,listOf(childTask),null,root,steer=true)
      val follow=ContinuousTimeline.owner()
      val followTask=childTask.copy(id="follow-task",owner=follow,question="Chi phí bao nhiêu?")
      store.saveRuntime(AgentWebConversation(id=follow,activeUser=followTask.question),false,listOf(followTask),null,root)
      assertEquals(listOf(child),store.steeringInputs(root).map{it.owner})
      store.saveRuntime(parent,true,listOf(task),null,deliveredInputs=listOf(child))
      assertFalse(store.steeringDelivered(child))
      val finished=parent.copy(activeAnswer="Kết quả",turns=listOf(ChatTurn("U46","Kết quả")))
      val events=listOf(WorkEvent(1,"Done"))
      store.saveRuntime(finished,false,emptyList(),task.id,deliveredInputs=listOf(child,follow),activityPosition=0,events=events)
      assertTrue(store.steeringDelivered(child))
      assertFalse(store.steeringDelivered(follow))
      assertEquals(events,store.workActivity(root,0))
      assertTrue(store.steeringInputs(root).isEmpty())
      assertTrue(store.taskJournal().any{it.id==childTask.id})
      store.remove(root)
      assertTrue(store.workActivity(root,0).isEmpty())
    }finally{store.close()}
  }
  @Test fun lateReplyIsOnLatestMessagePageWithoutItsOldQuestion()=runBlocking{
    val store=AgentWebHistoryStore(context)
    try{
      val old=ContinuousTimeline.owner(1_700_000_000_000L)
      val start=ContinuousTimeline.time(old,0)
      store.upsert(AgentWebConversation(id=old,updatedAt=start,activeUser="long job"))
      repeat(45){i->
        val id=ContinuousTimeline.owner(start+100+i)
        store.upsert(AgentWebConversation(id=id,updatedAt=start+1000+i,turns=listOf(ChatTurn("question "+i,"reply "+i))))
      }
      store.upsert(AgentWebConversation(id=old,updatedAt=start+10_000,activeUser="long job",activeAnswer="late result",turns=listOf(ChatTurn("long job","late result"))))
      val latest=store.timelineMessagesPage(limit=40)
      assertEquals(old,latest.last().row.owner)
      assertTrue(latest.last().assistant)
      assertTrue(latest.none{it.row.owner==old&&!it.assistant})
      val all=latest.toMutableList()
      var cursor=latest.first()
      while(true){
        val older=store.timelineMessagesPage(cursor,limit=17)
        if(older.isEmpty())break
        assertTrue(older.none{event->all.any{it.key==event.key}})
        all.addAll(older);cursor=older.first()
      }
      assertEquals(92,all.size)
      assertEquals(92,all.map{it.key}.distinct().size)
      assertTrue(all.any{it.row.owner==old&&!it.assistant})
      assertEquals(1,store.timelineMessagesPage(query="late result").size)
    }finally{store.close()}
  }
  @Test fun redactOneRoleKeepsOtherRoleAndPreventsRestore()=runBlocking{
    val store=AgentWebHistoryStore(context)
    val owner=ContinuousTimeline.owner()
    val ref=MimiMessageRef(owner,0,false)
    try{
      store.upsert(AgentWebConversation(id=owner,turns=listOf(ChatTurn("secret request","answer")),activeUser="secret request",activeAnswer="answer"))
      assertEquals(setOf(owner),store.redactMessages(listOf(ref)))
      assertEquals("answer",store.timelineMessagesPage().single().row.answer)
      assertEquals(null,store.messageQuote(ref))
      assertTrue(store.timelineMessagesPage(query="secret request").isEmpty())
      store.setMessageFlags(listOf(ref),hidden=false)
      assertEquals(1,store.timelineMessagesPage().size)
      assertEquals(MimiMessagePolicy.DELETED,store.get(owner)?.turns?.single()?.user)
    }finally{store.close()}
  }
  @Test fun multipleImagesRemainDistinctInArchiveAndVisionPayload()=runBlocking{
    val store=AgentWebHistoryStore(context)
    val owner=ContinuousTimeline.owner()
    val first=byteArrayOf(1,2);val second=byteArrayOf(3,4)
    try{
      store.saveRuntime(AgentWebConversation(id=owner,turns=listOf(ChatTurn("photos","answer"))),false,emptyList(),null,
        media=listOf(MimiMedia("image","one.jpg","image/jpeg",first),MimiMedia("image_2","two.jpg","image/jpeg",second)))
      val items=store.mediaInfo(owner)
      assertEquals(2,items.size)
      assertTrue(first.contentEquals(store.mediaBytes(items.first{it.kind=="image"})))
      assertTrue(second.contentEquals(store.mediaBytes(items.first{it.kind=="image_2"})))
      val request=DashScopeClient.chatMessages("compare",first,emptyList(),"system",extraImages=listOf(second))
      val content=request.getJSONObject(request.length()-1).getJSONArray("content")
      assertEquals(3,content.length())
      assertEquals("image_url",content.getJSONObject(1).getString("type"))
      assertEquals("image_url",content.getJSONObject(2).getString("type"))
      assertTrue(content.getJSONObject(1).toString()!=content.getJSONObject(2).toString())
    }finally{store.close()}
  }
  @Test fun mediaChunksRoundTripAndCascade()=runBlocking{
    val store=AgentWebHistoryStore(context)
    val owner=ContinuousTimeline.owner()
    val bytes=ByteArray(300_000){(it%251).toByte()}
    try{
      store.saveRuntime(AgentWebConversation(id=owner,turns=listOf(ChatTurn("hello","world"))),false,emptyList(),null,media=listOf(MimiMedia("image","photo.jpg","image/jpeg",bytes)))
      assertTrue(bytes.contentEquals(store.mediaBytes(store.mediaInfo(owner).single())))
      store.remove(owner)
      assertTrue(store.mediaInfo(owner).isEmpty())
    }finally{store.close()}
  }
  @Test fun messageFlagsPersistAndCascade()=runBlocking{
    val store=AgentWebHistoryStore(context)
    val owner=ContinuousTimeline.owner()
    val user=MimiMessageRef(owner,0,false)
    try{
      store.upsert(AgentWebConversation(id=owner,turns=listOf(ChatTurn("hello","world"))))
      store.setMessageFlags(listOf(user),pinned=true,reaction="👍")
      assertEquals(1,store.timelineMessagesPage(pinnedOnly=true).size)
      assertEquals("👍",store.messageFlags(user).reaction)
      store.setMessageFlags(listOf(user),hidden=true)
      assertEquals(1,store.timelineMessagesPage().size)
      assertEquals("hello",store.get(owner)?.turns?.single()?.user)
      store.setMessageFlags(listOf(user),hidden=false)
      assertEquals(2,store.timelineMessagesPage().size)
      store.remove(owner)
      assertEquals(MimiMessageFlags(),store.messageFlags(user))
    }finally{store.close()}
  }
  @Test fun exactReplySurvivesReloadAndTargetDeletion()=runBlocking{
    val target=ContinuousTimeline.owner()
    val child=ContinuousTimeline.owner()
    val ref=MimiMessageRef(target,0,true)
    val writer=AgentWebHistoryStore(context)
    try{
      writer.upsert(AgentWebConversation(id=target,turns=listOf(ChatTurn("old question","old answer"),ChatTurn("other question","other answer"))))
      val request=TaskCheckpoint("reply-test",child,"follow up","chat","queued","qwen4-max",AiPolicy.DEFAULT_ENDPOINT,false)
      writer.saveRuntime(AgentWebConversation(id=child,activeUser="follow up"),false,listOf(request),null,target,replyRef=ref)
    }finally{writer.close()}
    val reader=AgentWebHistoryStore(context)
    try{
      assertEquals(ref,reader.replyQuote(child)?.ref)
      assertEquals("old answer",reader.replyQuote(child)?.text)
      reader.remove(target)
      assertEquals(null,reader.replyQuote(child))
      assertTrue(reader.get(child)!=null)
    }finally{reader.close()}
  }
  @Test fun messageIndexMigratesV10AndTracksRemoval()=runBlocking{
    val writer=AgentWebHistoryStore(context)
    val id=ContinuousTimeline.owner()
    try{writer.upsert(AgentWebConversation(id=id,turns=listOf(ChatTurn("old","answer"))))}finally{writer.close()}
    android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("agent_sessions.db").path,null,
      android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use{db->
      db.execSQL("DROP TRIGGER IF EXISTS message_event_insert")
      db.execSQL("DROP TRIGGER IF EXISTS message_event_update")
      db.execSQL("DROP TABLE message_events")
      db.version=10
    }
    val reader=AgentWebHistoryStore(context)
    try{
      assertEquals(2,reader.timelineMessagesPage().size)
      reader.upsert(AgentWebConversation(id=id,turns=listOf(ChatTurn("changed","new answer")),activeUser="pending"))
      assertEquals(4,reader.timelineMessagesPage().size)
      assertTrue(reader.timelineMessagesPage(query="old").isEmpty())
      reader.remove(id)
      assertTrue(reader.timelineMessagesPage().isEmpty())
    }finally{reader.close()}
  }
  @Test fun indexedTimelineMigratesV9AndKeepsPendingAfterTurnChanges()=runBlocking{
    val writer=AgentWebHistoryStore(context)
    val owner="old-v9"
    val original=AgentWebConversation(id=owner,updatedAt=100,turns=listOf(ChatTurn("A","B")),activeUser="C",activeAnswer="")
    try{writer.upsert(original)}finally{writer.close()}
    android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("agent_sessions.db").path,null,
      android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use{database->
      for(trigger in listOf("timeline_session_insert","timeline_session_update","timeline_key_insert","timeline_key_delete"))database.execSQL("DROP TRIGGER IF EXISTS "+trigger)
      database.execSQL("DROP TABLE message_events")
      database.execSQL("DROP TABLE timeline_keys")
      database.execSQL("DROP TABLE work_activity")
      database.execSQL("DROP TABLE work_links")
      database.execSQL("CREATE TABLE work_links(owner TEXT PRIMARY KEY REFERENCES sessions(id) ON DELETE CASCADE,parent TEXT NOT NULL,question TEXT NOT NULL,created INTEGER NOT NULL)")
      database.execSQL("CREATE INDEX work_links_parent ON work_links(parent,created)")
      database.version=9
    }
    val reader=AgentWebHistoryStore(context)
    try{
      val rows=reader.timelinePage()
      assertEquals(2,rows.size)
      assertEquals("C",rows.last().user)
      assertFalse(rows.last().complete)
      reader.upsert(original.copy(turns=listOf(ChatTurn("A2","B2"),ChatTurn("X","Y"))))
      val updated=reader.timelinePage()
      assertEquals(3,updated.size)
      assertEquals("C",updated.last().user)
      assertEquals(2,updated.last().position)
      assertFalse(updated.last().complete)
      reader.remove(owner)
      assertTrue(reader.timelinePage().isEmpty())
    }finally{reader.close()}
  }
}
