package com.hyperosplus.app.ai
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hyperosplus.app.agent.ZaloConversationPolicy
import com.hyperosplus.app.agent.ZaloConversationPolicy.Line
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MimiZaloReadTest {
  @Test fun onlyRequestedDateSurvivesSyntheticMultiPageTranscript(){
    val date=LocalDate.of(2026,12,15)
    val pages=listOf(
      listOf(Line("Tiếp theo",false)),
      listOf(Line("14/12/2026",true),Line("Không được lấy ngày cũ",false),Line("15/12/2026",true),Line("Đúng ngày",false))
    )
    val g=ZaloConversationPolicy.betweenPages(pages,date,date)
    assertEquals(listOf("Đúng ngày","Tiếp theo"),g.messages)
    assertTrue(g.sawOlderDate)
    assertTrue(ZaloConversationPolicy.explicitlyNamed("Tóm tắt Zalo với QA Mai hôm nay","QA Mai"))
    assertFalse(ZaloConversationPolicy.explicitlyNamed("Tóm tắt Zalo hôm nay","QA Mai"))
  }
}
