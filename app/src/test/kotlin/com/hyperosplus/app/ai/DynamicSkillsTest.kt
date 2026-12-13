package com.hyperosplus.app.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DynamicSkillsTest{
  @Test fun learnsOnlyGenericMetadataAndRequiresApproval(){
    var c=SkillCatalog()
    repeat(3){i->c=DynamicSkills.record(c,"id-$i","phân tích chi phí secret sample",listOf("calculate" to true))}
    assertEquals(1,c.skills.size);assertFalse(c.skills.single().enabled)
    assertFalse(DynamicSkills.encode(c).contains("secret sample"))
    assertEquals(c,DynamicSkills.record(c,"id-2","phân tích chi phí",listOf("calculate" to true)))
    assertEquals(c,DynamicSkills.decode(DynamicSkills.encode(c)))
  }
  @Test fun versionsAndRollback(){
    val c=DynamicSkills.revise(SkillCatalog(),null,"Kế hoạch",SkillTopic.PLAN,listOf(Specialist.ANALYST),"",true)
    val s=c.skills.single()
    val edited=DynamicSkills.revise(c,s.id,"Kế hoạch mới",s.topic,listOf(Specialist.REVIEWER),"",true)
    assertEquals(2,edited.active().single().version)
    val restored=DynamicSkills.rollback(edited,s.ref)
    assertTrue(restored.active().isEmpty());assertEquals(3,restored.skills.maxOf{it.version})
    assertEquals(1,DynamicSkills.select(c,"lập kế hoạch").size)
  }
  @Test fun independentSpecialistsReturnPartialFailure()=runBlocking{
    val results=SpecialistTeam.run(listOf(Specialist.ANALYST,Specialist.REVIEWER),"test","",""){role,_->
      if(role==Specialist.REVIEWER)error("synthetic") else "finding"
    }
    assertTrue(results.first().ok);assertFalse(results.last().ok)
  }
  @Test fun exactApprovedVersionAndDeviceScope(){
    val catalog=DynamicSkills.revise(SkillCatalog(),null,"Kế hoạch",SkillTopic.PLAN,listOf(Specialist.ANALYST),"",true)
    val ref=catalog.active().single().ref
    val scope=AgentGraph.scope("lập kế hoạch",false,false,catalog=catalog)
    assertTrue(scope.permitted(AgentGraph.Action("dynamic",ref)))
    assertFalse(scope.permitted(AgentGraph.Action("dynamic","fake@1")))
    assertTrue(scope.permitted(AgentGraph.Action("team","ANALYST,REVIEWER")))
    assertFalse(scope.permitted(AgentGraph.Action("team","REVIEWER,REVIEWER")))
    val device=AgentGraph.scope("lập kế hoạch",true,true,device=true,catalog=catalog)
    assertFalse(device.permitted(AgentGraph.Action("dynamic",ref)))
    assertFalse(device.permitted(AgentGraph.Action("team","ANALYST,REVIEWER")))
  }
}
