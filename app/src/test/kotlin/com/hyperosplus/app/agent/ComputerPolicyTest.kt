package com.hyperosplus.app.agent

import org.junit.Assert.*
import org.junit.Test

class ComputerPolicyTest{
  private fun node(kind:ComputerControl,match:Boolean=false)=ComputerNode(1,"id","",kind,0,0,100,100,match,true,true)
  @Test fun onlyApprovedControlsAndExactQuery(){
    val input=node(ComputerControl.SEARCH_INPUT)
    assertTrue(ComputerPolicy.permitted(ComputerDecision(ComputerAction.TYPE,1),listOf(input),"cats",false))
    assertFalse(ComputerPolicy.permitted(ComputerDecision(ComputerAction.TYPE,1),listOf(input),"",false))
    assertFalse(ComputerPolicy.permitted(ComputerDecision(ComputerAction.SUBMIT,1),listOf(input),"cats",false))
    assertTrue(ComputerPolicy.permitted(ComputerDecision(ComputerAction.SUBMIT,1),listOf(input.copy(queryMatches=true)),"cats",false))
    assertFalse(ComputerPolicy.permitted(ComputerDecision(ComputerAction.CLICK,1),listOf(node(ComputerControl.OTHER)), "",false))
    assertFalse(ComputerPolicy.permitted(ComputerDecision(ComputerAction.NEXT_APP),emptyList(),"",false))
  }
  @Test fun rejectsCoordinatesAndGeneratedText(){
    assertNull(ComputerPolicy.parse("""{"action":"CLICK","x":50,"y":10}"""))
    assertNull(ComputerPolicy.parse("""{"action":"TYPE","id":1,"text":"other"}"""))
    assertNull(ComputerPolicy.parse("""{"action":"CLICK","id":1} garbage"""))
    assertNotNull(ComputerPolicy.parse("""{"action":"TAKEOVER","note":"user input needed"}"""))
  }
  @Test fun rejectsSensitiveAndUnknownControls(){
    assertFalse(ComputerPolicy.validGoal("gửi tin nhắn"))
    assertFalse(ComputerPolicy.validGoal("thanh toán"))
    assertEquals(ComputerControl.OTHER,ComputerPolicy.classify("com.android.chrome","id/button","Buy",false,true,false,false,false))
    assertEquals(ComputerControl.OTHER,ComputerPolicy.classify(AgentPolicy.TARGET,"id/unknown","Unknown",false,true,false,false,false))
    assertEquals(ComputerControl.NAVIGATION,ComputerPolicy.classify(AgentPolicy.TARGET,"com.google.android.youtube:id/menu_item_search","Search",false,true,false,false,false))
    assertFalse(ComputerPolicy.sameTarget(node(ComputerControl.NAVIGATION),node(ComputerControl.NAVIGATION).copy(left=10)))
  }
  @Test fun journalOmitsScreenContentAndPreservesUncertainStep(){
    val task=ComputerTask(owner="chat",goal="Find cats",packages=listOf(AgentPolicy.TARGET),query="cats",vision=true,
      model="qwen4-max",endpoint="https://dashscope-intl.aliyuncs.com/compatible-mode/v1",visionModel="qwen-vl-plus",steps=1,pending="TYPE",phase="running",result="private screenshot summary")
    val raw=ComputerJournal.encode(task)
    assertFalse(raw.toString(Charsets.UTF_8).contains("private screenshot"))
    val restored=ComputerJournal.decode(raw)
    assertEquals("TYPE",restored.pending)
    assertEquals(1,restored.steps)
    assertEquals("",restored.result)
  }
  @Test fun multipleAppsRequireFreshObservationAndMatchingField(){
    val input=node(ComputerControl.SEARCH_INPUT)
    val second=input.copy(id=2,queryMatches=true)
    assertFalse(ComputerPolicy.permitted(ComputerDecision(ComputerAction.SUBMIT,1),listOf(input,second),"cats",false))
    assertFalse(ComputerPolicy.permitted(ComputerDecision(ComputerAction.DONE),emptyList(),"",true))
    assertTrue(ComputerPolicy.permitted(ComputerDecision(ComputerAction.DONE),emptyList(),"",false))
    assertTrue(ComputerPolicy.permitted(ComputerDecision(ComputerAction.NEXT_APP),emptyList(),"",true))
  }

  @Test fun approvedInstalledAppUsesGenericControlsWithoutPackageAllowlist(){
    val pkg="com.example.reader"
    assertTrue(ComputerPolicy.validPackage(pkg))
    assertFalse(ComputerPolicy.validPackage("not a package"))
    assertEquals(ComputerControl.OTHER,ComputerPolicy.classify(pkg,"id/search","Search",false,true,false,false,false))
    assertEquals(ComputerControl.NAVIGATION,ComputerPolicy.classify(pkg,"id/search","Search",false,true,false,false,false,scoped=true))
    assertEquals(ComputerControl.SEARCH_INPUT,ComputerPolicy.classify(pkg,"id/search_input","Search",true,true,false,false,false,scoped=true))
    assertEquals(ComputerControl.OTHER,ComputerPolicy.classify(pkg,"id/body","Message",true,true,false,false,false,scoped=true))
    assertEquals(ComputerControl.NAVIGATION,ComputerPolicy.classify(pkg,"id/result","Result title",false,true,false,false,false,scoped=true))
    assertEquals(ComputerControl.SCROLL,ComputerPolicy.classify(pkg,"id/list","Results",false,false,true,true,true,scoped=true))
    assertEquals(ComputerControl.OTHER,ComputerPolicy.classify(pkg,"id/send","Send",false,true,false,false,false,scoped=true))
    assertEquals(ComputerControl.OTHER,ComputerPolicy.classify(pkg,"id/toggle","Wi-Fi",false,true,false,false,false,scoped=true))
    assertEquals(ComputerControl.OTHER,ComputerPolicy.classify(pkg,"id/button","",false,true,false,false,false,scoped=true))
  }
  @Test fun scopedJournalRetainsApprovedPackageAndNoScreenContent(){
    val t=ComputerTask(owner="chat",goal="Find cats",packages=listOf("com.example.reader"),query="cats",vision=false,
      model="qwen4-max",endpoint="https://dashscope-intl.aliyuncs.com/compatible-mode/v1",scoped=true,result="screen content")
    val restored=ComputerJournal.decode(ComputerJournal.encode(t))
    assertTrue(restored.scoped)
    assertEquals(t.packages,restored.packages)
    assertEquals("",restored.result)
    assertTrue(runCatching{ComputerJournal.decode(ComputerJournal.encode(t.copy(scoped=false)))}.isFailure)
  }
  @Test fun submitRequiresRealImeAction(){
    val input=node(ComputerControl.SEARCH_INPUT,true).copy(canSubmit=false)
    assertFalse(ComputerPolicy.permitted(ComputerDecision(ComputerAction.SUBMIT,1),listOf(input),"cats",false))
  }
}
