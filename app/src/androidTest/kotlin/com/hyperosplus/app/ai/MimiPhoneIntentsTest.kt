package com.hyperosplus.app.ai

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MimiPhoneIntentsTest {
  @Test fun draftCarriesVietnameseSubjectAndBodyOnBothHandoffPaths() {
    val draft = PhoneAction.DraftEmail("sample+draft@example.invalid", "Báo cáo & bản nháp", "Dòng một\nDòng hai? & ghi chú")
    val intent = MimiPhoneIntents.emailDraft(draft)
    assertEquals(Intent.ACTION_SENDTO, intent.action)
    val data = requireNotNull(intent.data)
    assertEquals("mailto", data.scheme)
    val encoded = requireNotNull(data.encodedSchemeSpecificPart)
    assertEquals(draft.to, Uri.decode(encoded.substringBefore('?')))
    val values = encoded.substringAfter('?').split('&').associate { it.substringBefore('=') to Uri.decode(it.substringAfter('=')) }
    assertEquals(mapOf("subject" to draft.subject, "body" to draft.body.replace("\n", "\r\n")), values)
    assertArrayEquals(arrayOf(draft.to), intent.getStringArrayExtra(Intent.EXTRA_EMAIL))
    assertEquals(draft.subject, intent.getStringExtra(Intent.EXTRA_SUBJECT))
    assertEquals(draft.body, intent.getStringExtra(Intent.EXTRA_TEXT))
  }

  @Test fun directionsOpensMapRouteWithTheDestinationNotTheHomePage() {
    val action = PhoneAction.Directions("Điểm thử & mốc", mode = "walking")
    val intent = MimiPhoneIntents.directions(action)
    val uri = requireNotNull(intent.data)
    assertEquals(Intent.ACTION_VIEW, intent.action)
    assertEquals("www.google.com", uri.host)
    assertEquals("/maps/dir/", uri.path)
    assertEquals("1", uri.getQueryParameter("api"))
    assertEquals(action.destination, uri.getQueryParameter("destination"))
    assertEquals("walking", uri.getQueryParameter("travelmode"))
    assertNull(uri.getQueryParameter("origin"))
  }

  @Test fun alarmUsesSystemClockAndRoundsRelativeTimeAcrossMidnight() {
    val intent = MimiPhoneIntents.clockAlarm(PhoneAction.Alarm(0, 0, "Kiểm thử", 2), LocalTime.of(23, 58, 20))
    assertEquals(AlarmClock.ACTION_SET_ALARM, intent.action)
    assertEquals(0, intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
    assertEquals(1, intent.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
    assertTrue(intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
  }
}
