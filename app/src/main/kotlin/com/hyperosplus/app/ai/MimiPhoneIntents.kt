package com.hyperosplus.app.ai

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import java.time.LocalTime

/** Android may honor either mailto query fields or Intent extras. Never sends a message. */
internal object MimiPhoneIntents {
  fun directions(action: PhoneAction.Directions): Intent {
    val url = Uri.Builder().scheme("https").authority("www.google.com").path("/maps/dir/")
      .appendQueryParameter("api", "1").appendQueryParameter("destination", action.destination).apply {
        if (action.origin.isNotBlank()) appendQueryParameter("origin", action.origin)
        if (action.mode.isNotBlank()) appendQueryParameter("travelmode", action.mode)
      }.build()
    return Intent(Intent.ACTION_VIEW, url)
  }

  fun emailDraft(draft: PhoneAction.DraftEmail): Intent {
    val subject = draft.subject.replace(Regex("[\\r\\n]+"), " ")
    val body = draft.body.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n")
    val uri = Uri.parse("mailto:" + Uri.encode(draft.to, "@") +
      "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body))
    return Intent(Intent.ACTION_SENDTO, uri)
      .putExtra(Intent.EXTRA_EMAIL, arrayOf(draft.to))
      .putExtra(Intent.EXTRA_SUBJECT, subject)
      .putExtra(Intent.EXTRA_TEXT, draft.body)
  }

  fun clockAlarm(alarm: PhoneAction.Alarm, now: LocalTime = LocalTime.now()): Intent {
    val target = alarm.inMinutes?.let { minutes ->
      now.plusMinutes(minutes.toLong()).let { if (it.second != 0 || it.nano != 0) it.plusMinutes(1) else it }
    }
    return Intent(AlarmClock.ACTION_SET_ALARM)
      .putExtra(AlarmClock.EXTRA_HOUR, target?.hour ?: alarm.hour)
      .putExtra(AlarmClock.EXTRA_MINUTES, target?.minute ?: alarm.minute)
      .putExtra(AlarmClock.EXTRA_MESSAGE, alarm.label)
      .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
  }
}
