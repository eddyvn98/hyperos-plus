package com.hyperosplus.app.ai

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** One replaceable, approximate, local reminder. No exact alarm, boot or AI background calls. */
internal object Reminders {
  private const val ACTION = "com.hyperosplus.ai.REMINDER"
  private const val CHANNEL = "ai_reminders"
  fun allowed(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
      context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

  private fun pending(context: Context, flags: Int, label: String? = null): PendingIntent? =
    PendingIntent.getBroadcast(context, 80,
      Intent(context, ReminderReceiver::class.java).setAction(ACTION).putExtra("label", label),
      flags or PendingIntent.FLAG_IMMUTABLE)

  fun schedule(context: Context, minutes: Int, label: String): Boolean {
    if (!allowed(context) || !AiPolicy.validReminder(minutes, label)) return false
    return try {
      val alarm = pending(context, PendingIntent.FLAG_UPDATE_CURRENT, label) ?: return false
      context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
        AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + minutes * 60_000L, alarm)
      true
    } catch (_: RuntimeException) { false }
  }

  fun cancel(context: Context) {
    pending(context, PendingIntent.FLAG_NO_CREATE)?.let {
      context.getSystemService(AlarmManager::class.java).cancel(it)
      it.cancel()
    }
  }

  fun receive(context: Context, intent: Intent) {
    if (intent.action != ACTION || !allowed(context)) return
    val label = intent.getStringExtra("label") ?: return
    if (!AiPolicy.validReminder(1, label)) return
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "AI reminders", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(context, 81, Intent(context, AssistantActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    manager.notify(80, NotificationCompat.Builder(context, CHANNEL)
      .setSmallIcon(com.hyperosplus.app.R.drawable.ic_quick_tools)
      .setContentTitle("HyperOS AI · Nhắc việc").setContentText(label)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setContentIntent(open).setAutoCancel(true).build())
  }
}

class ReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    runCatching { Reminders.receive(context, intent) }
  }
}
