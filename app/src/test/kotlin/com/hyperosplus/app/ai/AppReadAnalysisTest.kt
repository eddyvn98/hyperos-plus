package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class AppReadAnalysisTest{
 @Test fun groupsPreserveAllApprovedSnapshots(){
   val inputs=List(10){i->"App "+i+"\n"+"x".repeat(3500)}
   val groups=AppReadAnalysis.groups(inputs,"Tóm tắt")
   assertTrue(groups.size>1)
   assertEquals(inputs.joinToString("\n\n"),groups.joinToString("\n\n"))
   assertTrue(groups.all{it.length<AiPolicy.MAX_TEXT})
 }
}
