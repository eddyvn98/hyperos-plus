package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class WorkflowSkillsTest{
 @Test fun learnOnlyObservedWebAndReuseStablePlan(){
   val query="Nghiên cứu sâu Morphe mã nguồn"
   val job=ResearchJob("id","owner",query,"endpoint","model",
     listOf("Morphe mã nguồn","Morphe giấy phép"),
     listOf(ResearchFinding("a",listOf("https://example.com/a"),true),ResearchFinding("b",listOf("https://example.org/b"),true)),
     "complete","report",1234)
   val recipe=checkNotNull(WorkflowSkills.learn(job))
   assertTrue(WorkflowSkills.reusable(recipe,query))
   assertFalse(WorkflowSkills.reusable(recipe,query+" hôm nay"))
   assertNull(WorkflowSkills.learn(job.copy(findings=job.findings.map{it.copy(searched=false)})))
   assertNull(WorkflowSkills.learn(job.copy(stage="web")))
   assertEquals(recipe.queries,WorkflowSkills.decode(WorkflowSkills.encode(recipe.queries)))
 }
 @Test fun locatesRelevantWindowWithinLongLine(){
   val text="Morphe "+"x".repeat(5000)+" Morphe port 19374 firmware "+"z".repeat(5000)
   val result=SessionRecall.relevantExcerpt(text,setOf("morphe","port","19374","firmware"),600)
   assertTrue(result.contains("19374"));assertTrue(result.length<=600)
 }
 @Test fun sameSessionFindsMiddleFact(){
   val old=ChatTurn("Firmware", "a".repeat(5000)+"\nMorphe port 19374\n"+"b".repeat(5000))
   val history=listOf(old)+List(60){ChatTurn("Other","x".repeat(3000))}
   assertTrue(SessionContext.prepare(history,"Morphe port?","system",false).archive.contains("19374"))
 }
}
