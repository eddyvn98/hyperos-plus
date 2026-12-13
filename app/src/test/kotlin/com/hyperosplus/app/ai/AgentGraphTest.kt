package com.hyperosplus.app.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AgentGraphTest{
  @Test fun routingAndScope(){
    assertTrue(AgentGraph.requested("Phân tích chi phí và đề xuất kế hoạch"))
    assertTrue(AgentGraph.requested("agent: kiểm tra"))
    assertFalse(AgentGraph.requested("Xin chào"))
    val scope=AgentGraph.scope("Đọc https://example.com/page",true,true)
    assertTrue(scope.permitted(AgentGraph.Action("page","https://example.com/page")))
    assertFalse(scope.permitted(AgentGraph.Action("page","https://example.org/")))
    assertFalse(AgentGraph.scope("đọc https://example.com/",false,true).permitted(AgentGraph.Action("search")))
    assertFalse(scope.permitted(AgentGraph.Action("send","")))
    assertNull(AgentGraph.parse("{\"tool\":\"memory\",\"arg\":\"\",\"extra\":true}"))
  }
  @Test fun failureReplansAndDoesNotRepeat()=runBlocking{
    val scope=AgentGraph.scope("test",false,false)
    val decisions=ArrayDeque(listOf("{\"tool\":\"memory\",\"arg\":\"\"}","{\"tool\":\"memory\",\"arg\":\"\"}","{\"tool\":\"finish\",\"arg\":\"summarize\"}"))
    var calls=0;var saved=""
    val state=AgentGraph.traverse(scope,"",{saved=it},{decisions.removeFirst()},
      {calls++;throw IllegalStateException("synthetic")},{"reviewed"},{_,_->})
    assertEquals(1,calls);assertEquals(2,state.observations.size)
    assertFalse(state.observations.first().ok)
    assertEquals("reviewed",state.review)
    assertEquals(state,AgentGraph.decode(saved,scope))
  }
  @Test fun resumesAfterObservationWithoutRepeatingTool()=runBlocking{
    val scope=AgentGraph.scope("test",false,false)
    var saved="";var calls=0
    val interrupted=runCatching{
      AgentGraph.traverse(scope,"",{saved=it},{s->if(s.observations.isEmpty())"{\"tool\":\"memory\",\"arg\":\"\"}" else error("synthetic kill")},
        {a->calls++;AgentGraph.Observation(a,true,"result")},{"reviewed"},{_,_->})
    }
    assertTrue(interrupted.isFailure)
    val state=AgentGraph.traverse(scope,saved,{saved=it},{"{\"tool\":\"finish\",\"arg\":\"summarize\"}"},
      {error("Must not repeat tool")},{"reviewed"},{_,_->})
    assertEquals(1,calls);assertEquals("result",state.observations.single().text)
    assertEquals("reviewed",state.review)
  }
  @Test fun invalidPlannerStopsAtBudget()=runBlocking{
    val scope=AgentGraph.scope("test",false,false)
    val state=AgentGraph.traverse(scope,"",{},{"not json"},{error("Invalid tool")},{"checked"},{_,_->})
    assertEquals(AgentGraph.MAX_STEPS,state.observations.size)
    assertNotNull(state.plan)
  }
  @Test fun batchCompletesAndPersistsEachResult()=runBlocking{
    val scope=AgentGraph.scope("Read https://example.com/",true,true)
    val batch="""{"parallel":[{"tool":"memory","arg":""},{"tool":"page","arg":"https://example.com/"}]}"""
    val gates=kotlinx.coroutines.CompletableDeferred<Unit>()
    val started=java.util.concurrent.atomic.AtomicInteger()
    val counts=mutableListOf<Int>()
    val state=AgentGraph.traverse(scope,"",{counts.add(AgentGraph.decode(it,scope).observations.size)},
      {s->if(s.observations.isEmpty())batch else """{"tool":"finish","arg":"done"}"""},
      {a->if(started.incrementAndGet()==2)gates.complete(Unit);kotlinx.coroutines.withTimeout(3000){gates.await()};AgentGraph.Observation(a,true,a.tool)},
      {"checked"},{_,_->})
    assertEquals(2,state.observations.size)
    assertTrue(counts.containsAll(listOf(0,1,2)))
  }
  @Test fun nestedToolCheckpointSurvivesCancellation()=runBlocking{
    val scope=AgentGraph.scope("Plan",false,false)
    var saved=""
    val failed=runCatching{
      AgentGraph.traverse(scope,"",{saved=it},{"""{"tool":"skill","arg":"PLAN"}"""},{error("Wrong adapter")},{"review"},{_,_->},
        {_,_,save->save("draft");throw kotlinx.coroutines.CancellationException("synthetic")})
    }
    assertTrue(failed.isFailure)
    assertEquals("draft",AgentGraph.decode(saved,scope).toolNotes)
    val done=AgentGraph.traverse(scope,saved,{saved=it},{"""{"tool":"finish","arg":"done"}"""},{error("Wrong adapter")},{"review"},{_,_->},
      {a,notes,_->assertEquals("draft",notes);AgentGraph.Observation(a,true,"final")})
    assertEquals("final",done.observations.single().text)
    assertEquals("",done.toolNotes)
  }
  @Test fun budgetAndRegistry(){
    assertEquals(8,GraphToolRegistry.budget("max","task"))
    assertEquals(4,GraphToolRegistry.budget("low","task"))
    val scope=AgentGraph.scope("task",false,false)
    assertFalse(GraphToolRegistry.available("browser",scope))
    assertTrue(scope.permitted(AgentGraph.Action("skill","PLAN")))
    assertFalse(scope.permitted(AgentGraph.Action("skill","SHELL")))
  }
  @Test fun legacyCheckpointMigratesWeightedBudget(){
    val scope=AgentGraph.scope("test",true,true)
    val old=AgentGraph.State(observations=listOf(
      AgentGraph.Observation(AgentGraph.Action("search"),true,"a"),
      AgentGraph.Observation(AgentGraph.Action("memory"),true,"b"),
      AgentGraph.Observation(AgentGraph.Action("calculate","{}"),false,"c"),
      AgentGraph.Observation(AgentGraph.Action("invalid"),false,"d")))
    val legacy=org.json.JSONObject(AgentGraph.encode(old)).apply{
      put("version",1);remove("budget");remove("queued");remove("toolNotes")
    }.toString()
    val restored=AgentGraph.decode(legacy,scope)
    assertEquals(5,restored.budget)
    assertEquals(old.observations,restored.observations)
  }
  @Test fun reviewerRequestsOneAdditionalValidTool()=runBlocking{
    val scope=AgentGraph.scope("test",false,false)
    var reviews=0;var calls=0
    val result=AgentGraph.traverse(scope,"",{}, {"""{"tool":"finish","arg":"summary"}"""},
      {a->calls++;AgentGraph.Observation(a,true,"evidence")},
      {reviews++;if(reviews==1)"""{"verdict":"more","notes":"need recall","next":{"tool":"memory","arg":""}}""" else """{"verdict":"ready","notes":"checked"}"""},{_,_->})
    assertEquals(1,calls);assertEquals(2,reviews);assertEquals(1,result.reviewPasses)
    assertEquals("checked",result.review)
  }
  @Test fun approvedDeviceScopeExcludesWebAndRecall()=runBlocking{
    val scope=AgentGraph.scope("read https://example.com/",true,true,device=true)
    assertFalse(scope.permitted(AgentGraph.Action("search")))
    assertFalse(scope.permitted(AgentGraph.Action("memory")))
    assertTrue(scope.permitted(AgentGraph.Action("device")))
    val result=AgentGraph.traverse(scope,"",{}, {"""{"tool":"finish","arg":"summary"}"""},
      {a->AgentGraph.Observation(a,true,"approved")},{"checked"},{_,_->})
    assertEquals("device",result.observations.single().action.tool)
  }
  @Test fun localRecallExpansionRequiresRelevantTerm(){
    val scope=AgentGraph.scope("compare Mimi browser",false,false)
    assertTrue(scope.permitted(AgentGraph.Action("memory","Mimi web crawler")))
    assertFalse(scope.permitted(AgentGraph.Action("memory","unrelated accounts")))
    assertFalse(scope.permitted(AgentGraph.Action("memory","Mimi api key")))
    assertTrue(AgentGraph.requested("agent koog: plan"))
    assertEquals("plan",AgentGraph.goal("agent koog: plan"))
  }
  @Test fun usageCountsOnceAndRestores()=runBlocking{
    val meter=GraphMeter.restore("")
    kotlinx.coroutines.withContext(meter){
      val first=checkNotNull(GraphMeter.ticket())
      first.finish(30);first.finish(900)
      val second=checkNotNull(GraphMeter.ticket());second.finish(null)
    }
    val saved=meter.checkpoint(AgentGraph.encode(AgentGraph.State()))
    val restored=GraphMeter.restore(saved).snapshot()
    assertEquals(2,restored.calls);assertEquals(1,restored.reported);assertEquals(30L,restored.tokens)
  }
  @Test fun completedAnswerCheckpointSurvivesWithoutPlannerReplay()=runBlocking{
    val scope=AgentGraph.scope("test",false,false)
    val done=AgentGraph.State(plan="summary",review="checked",finalAnswer="completed response")
    val restored=AgentGraph.traverse(scope,AgentGraph.encode(done),{},
      {error("planner must not run")},{error("tool must not run")},{error("review must not run")},{_,_->})
    assertEquals(done,restored)
  }
  @Test fun nestedFailureBeforeFirstCheckpointCanReplan()=runBlocking{
    val scope=AgentGraph.scope("test",false,false)
    var decisions=0
    val result=AgentGraph.traverse(scope,"",{},
      {if(decisions++==0)"""{"tool":"skill","arg":"PLAN"}""" else """{"tool":"finish","arg":"done"}"""},
      {error("wrong adapter")},{"reviewed"},{_,_->},{_,_,_->throw IllegalStateException("synthetic")})
    assertFalse(result.observations.single().ok)
    assertEquals("reviewed",result.review)
  }
}
