package com.hyperosplus.app.ai
import org.junit.Assert.*
import org.junit.Test
class SessionRecallTest {
 @Test fun accentAndSpecificRecall(){
   assertTrue("morphe" in SessionRecall.queryTerms("Tìm lại Morphe",emptyList()))
   assertEquals(SessionRecall.normalize("Hà Nội"),SessionRecall.normalize("Ha Noi"))
   assertTrue(SessionRecall.needed("Tìm lại cổng Morphe",listOf(ChatTurn("Morphe","Đang tìm"))))
 }
 @Test fun filtersSecretsAndLabelsOldAssistantEvidence(){
   val good=RecallHit("old","Dự án",1000,3,ChatTurn("Morphe dùng cổng 19374","Đã ghi nhận"))
   val bad=good.copy(position=4,turn=ChatTurn("Morphe API key: sk-secretsecretsecret","secret"))
   val text=SessionRecall.context("Morphe cổng",emptyList(),listOf(bad,good))
   assertTrue(text.contains("19374"));assertTrue(text.contains("Dự án"));assertFalse(text.contains("sk-secret"))
   assertTrue(text.contains("chưa chắc đúng"))
 }
 @Test fun extractsMiddleOfLongAnswer(){
   val h=RecallHit("a","Test",0,0,ChatTurn("Cấu hình máy", "intro\n"+"x".repeat(5000)+"\nMorphe port 19374\n"+"z".repeat(5000)))
   assertTrue(SessionRecall.context("Morphe port",emptyList(),listOf(h)).contains("19374"))
 }
}
