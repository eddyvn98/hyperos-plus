package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class UnifiedIntelligenceTest{
  @Test fun semanticRankingWithoutLexicalOverlap(){
    val vector="01".repeat(128)
    val opposite="ff".repeat(128)
    val candidates=sequenceOf(RecallVector("old",1,"",vector),RecallVector("irrelevant",0,"",opposite))
    assertEquals("old",HistorySemantic.rank(vector,candidates).single().session)
    assertTrue(HistorySemantic.rank("bad",emptySequence()).isEmpty())
  }
  @Test fun excludesSecretAndAttachmentTurns(){
    assertNull(HistorySemantic.candidate("a",0,ChatTurn("password: secret","test")))
    assertNull(HistorySemantic.candidate("a",0,ChatTurn("[Đính kèm]","data")))
    val c=checkNotNull(HistorySemantic.candidate("a",0,ChatTurn("Build a bicycle","Use frame and wheels")))
    assertEquals(64,c.fingerprint.length)
    assertNotEquals(c.fingerprint,HistorySemantic.candidate("a",0,ChatTurn("Build a bicycle","Use new wheels"))?.fingerprint)
  }
  @Test fun contextSelectionAndContinuation(){
    val items=listOf(UnifiedIntelligence.Item("Mimi Android","RUNNING","Bước 2/3",1000),
      UnifiedIntelligence.Item("Trip Paris","PAUSED","Bước 1/3",2000))
    val text=UnifiedIntelligence.relevant("Tiến độ Mimi",items)
    assertTrue(text.contains("Mimi Android"));assertFalse(text.contains("Trip Paris"))
    assertTrue(UnifiedIntelligence.continuation("Tiếp tục đi"))
    assertFalse(UnifiedIntelligence.continuation("Tiếp tục theo dõi giá"))
    assertFalse(UnifiedIntelligence.globalQuery("Xin chào"))
  }
  @Test fun responseHintsAndOperationalRanking(){
    assertTrue(UnifiedIntelligence.responseHint("So sánh hai loại").contains("bảng"))
    val c=SkillCatalog(stats=listOf(SkillPerformance(SkillTopic.COMPARE,"team",0,5),SkillPerformance(SkillTopic.COMPARE,"calculate",5,0)))
    assertTrue(DynamicSkills.hint(c,"so sánh").startsWith("calculate"))
  }
}
