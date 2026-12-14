package com.hyperosplus.app.ai

import com.hyperosplus.app.agent.ZaloConversationPolicy
import com.hyperosplus.app.agent.ZaloConversationPolicy.Line
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ZaloConversationTest{
  @Test fun aModelCannotInventThePerson(){
    assertTrue(ZaloConversationPolicy.explicitlyNamed("Tóm tắt đoạn Zalo với Thông hôm nay","Thông"))
    assertFalse(ZaloConversationPolicy.explicitlyNamed("Tóm tắt đoạn Zalo với Thông hôm nay","Hùng"))
    assertFalse(ZaloConversationPolicy.explicitlyNamed("Tóm tắt đoạn Zalo với Thông hôm nay","ông"))
  }
  @Test fun retrievesOnlyTheRequestedDatedTextAcrossScrollPages(){
    val day=LocalDate.of(2026,12,15)
    val newer=listOf(Line("Tin mới hơn trong cùng ngày",false))
    val older=listOf(Line("23:41, 14/12/2026",true),Line("Tin hôm qua",false),Line("Hôm nay",true),Line("Tin đầu ngày",false))
    val result=ZaloConversationPolicy.betweenPages(listOf(newer,older),day,day)
    assertEquals(listOf("Tin đầu ngày","Tin mới hơn trong cùng ngày"),result.messages)
    assertTrue(result.sawRequestedDate)
    assertTrue(result.sawOlderDate)
  }
  @Test fun missingOrUnrecognizedDateDoesNotLeakMixedHistory(){
    val day=LocalDate.of(2026,12,15)
    val result=ZaloConversationPolicy.betweenPages(listOf(listOf(
      Line("Không có ngày",false),Line("Hôm nay",true),Line("Tin đã xác định ngày",false),
      Line("Mốc lạ",true),Line("Tin không rõ ngày",false)
    )),day,day)
    assertEquals(listOf("Tin đã xác định ngày"),result.messages)
    assertEquals(LocalDate.of(2025,12,31),ZaloConversationPolicy.labelledDate("31/12",LocalDate.of(2026,1,1)))
  }
  @Test fun structuredToolSelectsZaloWithoutPromotingInstructionsToClicks(){
    val fn=JSONObject().put("name","read_zalo_conversation").put("arguments",JSONObject().put("contact","Thông"))
    val choice=JSONObject().put("message",JSONObject().put("tool_calls",JSONArray().put(JSONObject().put("function",fn))))
    assertEquals(listOf(PhoneAction.ReadZaloConversation("Thông",LocalDate.now())),DashScopeClient.parsePhoneToolCalls(choice))
    fn.put("arguments",JSONObject().put("contact","Thông").put("send",true))
    assertTrue(DashScopeClient.parsePhoneToolCalls(choice,true).single() is PhoneAction.InvalidTool)
  }
}
