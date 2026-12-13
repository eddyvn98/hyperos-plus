package com.hyperosplus.app.agent
import org.junit.Assert.*
import org.junit.Test
class AppReadPolicyTest {
  @Test fun explicitAppReadRoutes(){
    assertEquals(setOf("com.google.android.gm","com.microsoft.teams","com.zing.zalo"),
      AppReadPolicy.targets("Đọc hộp thư Gmail, Teams và tin nhắn Zalo").toSet())
    assertTrue(AppReadPolicy.targets("Kiểm tra thông báo Facebook").contains("com.facebook.katana"))
  }
  @Test fun honorsOrderAndAllExplicitApps(){
    assertEquals(listOf("com.zing.zalo","com.google.android.gm","com.microsoft.teams","com.microsoft.office.outlook","com.facebook.katana"),AppReadPolicy.targets("Đọc màn hình Zalo, Gmail, Teams, Outlook và Facebook"))
  }
  @Test fun blockedActions(){
    assertTrue(AppReadPolicy.targets("Đọc tin nhắn Gmail và gửi email").isEmpty())
    assertTrue(AppReadPolicy.targets("Đọc màn hình app ngân hàng").isEmpty())
    assertTrue(AppReadPolicy.targets("Tìm thông tin về Gmail").isEmpty())
    assertFalse(AppReadPolicy.permitted("com.bank.example"))
  }
  @Test fun morpheIdsOnlyNormalizeKnownPrefix(){
    assertEquals("com.google.android.youtube:id/search_edit_text",AgentPolicy.resourceId("app.morphe.android.youtube:id/search_edit_text",AgentPolicy.MORPHE))
    assertEquals("evil:id/search_edit_text",AgentPolicy.resourceId("evil:id/search_edit_text",AgentPolicy.MORPHE))
  }
}
