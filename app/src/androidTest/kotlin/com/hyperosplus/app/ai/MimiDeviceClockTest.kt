package com.hyperosplus.app.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MimiDeviceClockTest {
  @Test fun readsThePhoneLocalDateAndTimeWithoutLocationPermission() {
    val before = ZonedDateTime.now()
    val reading = ContextualWeb.clock()
    val after = ZonedDateTime.now()
    val clockText = reading.substringAfter(": ").substringBefore(" (")
    val measured = ZonedDateTime.parse(clockText, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    assertFalse(measured.toInstant().isBefore(before.toInstant()))
    assertFalse(measured.toInstant().isAfter(after.toInstant()))
    assertEquals(before.offset, measured.offset)
    assertTrue(reading.contains(ZoneId.systemDefault().id))
    assertTrue(reading.contains("không xác nhận vị trí vật lý"))
  }

  @Test fun acceptsClockToolButNeverTreatsItAsLocationPermission() {
    val event = JSONObject().put("name", MimiCallAgent.CLOCK).put("call_id", "device-clock").put("arguments", "{}")
    assertTrue(MimiCallAgent.clockCall(event))
    val function = JSONObject().put("name","get_device_clock").put("arguments","{}")
    val message = JSONObject().put("tool_calls",org.json.JSONArray().put(JSONObject().put("type","function").put("function",function)))
    assertEquals(listOf(PhoneAction.ReadClock), DashScopeClient.parsePhoneToolCalls(JSONObject().put("message",message)))
    event.put("arguments", "{\"gps\":true}")
    assertFalse(MimiCallAgent.clockCall(event))
  }

  @Test fun launcherUsesMimiLabelAndRealAdaptiveMascot() {
    val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
    val manager = ctx.packageManager
    val launch = android.content.Intent(android.content.Intent.ACTION_MAIN)
      .addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(ctx.packageName)
    val entry = manager.resolveActivity(launch, 0) ?: error("No launcher entry")
    assertEquals("Mimi", entry.loadLabel(manager).toString())
    val icon = entry.loadIcon(manager)
    assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
    icon as android.graphics.drawable.AdaptiveIconDrawable
    assertNotNull(icon.monochrome)
    val bitmap = android.graphics.Bitmap.createBitmap(108,108,android.graphics.Bitmap.Config.ARGB_8888)
    icon.setBounds(0,0,108,108)
    icon.draw(android.graphics.Canvas(bitmap))
    val orange = android.graphics.Color.parseColor("#F07449")
    val cream = android.graphics.Color.parseColor("#FFFBF4")
    var orangePixels=0; var creamPixels=0
    for(y in 0 until 108) for(x in 0 until 108) {
      val px=bitmap.getPixel(x,y)
      if(px==orange)orangePixels++
      if(px==cream)creamPixels++
    }
    assertTrue("No orange launcher background", orangePixels>100)
    assertTrue("No cream mascot face", creamPixels>100)
  }
}
