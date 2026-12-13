package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test

class GeneralSkillEngineTest{
  @Test fun parsesVietnameseAndEnglish(){
    assertEquals(GeneralSkill.DEBUG,GeneralSkillEngine.parse("kỹ năng sửa lỗi: sửa ứng dụng")?.skill)
    assertEquals("write a plan",GeneralSkillEngine.parse("skill PLAN: write a plan")?.goal)
    assertNull(GeneralSkillEngine.parse("skill shell: rm everything"))
    assertNull(GeneralSkillEngine.parse("kỹ năng phân tích: "))
  }
  @Test fun hintOnlyWhenRelevant(){
    assertTrue(GeneralSkillEngine.hint("Lập kế hoạch dự án").contains("Quy trình"))
    assertEquals("",GeneralSkillEngine.hint("Xin chào"))
  }
  @Test fun noteBudgetPreservesTailAndMarksTruncation(){
    val text=GeneralSkillEngine.boundedNotes("START"+"x".repeat(12000)+"END")
    assertTrue(text.startsWith("START"))
    assertTrue(text.endsWith("END"))
    assertTrue(text.contains("rút gọn"))
    assertTrue(text.length<=GeneralSkillEngine.MAX_NOTES)
  }
}
