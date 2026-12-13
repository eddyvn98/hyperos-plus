package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class ActionParserTest {
  @Test fun validActions() {
    assertEquals(PhoneAction.OpenApp("Zalo"), ActionParser.parse("""{"action":"open_app","name":"Zalo"}"""))
    assertEquals(PhoneAction.Dial("+84912345678"), ActionParser.parse("""{"action":"dial","number":"+84912345678"}"""))
    assertEquals(PhoneAction.Remind(10, "Test"), ActionParser.parse("""{"action":"remind","minutes":10,"label":"Test"}"""))
    assertTrue(ActionParser.parse("""{"action":"draft_sms","number":"123456","message":"Hello"}""") is PhoneAction.DraftSms)
  }

  @Test fun unknownAndExtraFieldsRejected() {
    listOf(
      """{"action":"shell","command":"id"}""",
      """{"action":"open_settings","page":"arbitrary_intent"}""",
      """{"action":"open_app","name":"X","intent":"malicious"}""",
      """{"action":"remind","minutes":"10","label":"Test"}""",
      """{"action":"remind","minutes":0,"label":"Test"}""",
      """{"action":"dial","number":"*123#"}""",
      """{"action":"dial","number":"123"} trailing""",
    ).forEach { assertNull(ActionParser.parse(it)) }
  }

  @Test fun dailyAndBatteryRulesAreBounded() {
    assertEquals(PhoneAction.Remind(10, "Test", daily = true),
      ActionParser.parse("""{"action":"remind_daily","minutes":10,"label":"Test"}"""))
    assertEquals(PhoneAction.Remind(10, "Test", batteryBelow = 20),
      ActionParser.parse("""{"action":"remind_if_battery_below","minutes":10,"label":"Test","batteryBelow":20}"""))
    assertNull(ActionParser.parse("""{"action":"remind_if_battery_below","minutes":10,"label":"Test","batteryBelow":101}"""))
  }
  @Test fun calendarRequiresOffsetsAndBoundedDuration() {
    assertTrue(AiPolicy.validCalendar("2027-01-01T10:00:00+07:00", "2027-01-01T11:00:00+07:00"))
    assertFalse(AiPolicy.validCalendar("2027-01-01T10:00:00", "2027-01-01T11:00:00"))
    assertFalse(AiPolicy.validCalendar("2027-01-01T11:00:00+07:00", "2027-01-01T10:00:00+07:00"))
  }
}
