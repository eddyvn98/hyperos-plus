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
import android.net.Uri
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class ReminderRule(
  val id: String, val label: String, val due: Long,
  val daily: Boolean = false, val batteryBelow: Int? = null,
)

/** Up to eight local, approximate reminders. No boot receiver or background AI. */
internal object Reminders {
  private const val ACTION = "com.hyperosplus.ai.REMINDER"
  private const val CHANNEL = "ai_reminders"
  private const val MAX_RULES = 8
  private const val DAY = 86_400_000L

  fun allowed(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
      context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

  private fun prefs(context: Context) = context.getSharedPreferences("ai_reminders_v2", Context.MODE_PRIVATE)
  private fun boot(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
  private fun pending(context: Context, id: String, flags: Int): PendingIntent? =
    PendingIntent.getBroadcast(context, 80,
      Intent(context, ReminderReceiver::class.java).setAction(ACTION)
        .setData(Uri.Builder().scheme("hyperos-ai").authority("reminder").appendPath(id).build()),
      flags or PendingIntent.FLAG_IMMUTABLE)

  fun list(context: Context): List<ReminderRule> = try {
    val p = prefs(context)
    val currentBoot = boot(context)
    if (currentBoot < 0 || p.getInt("boot", -2) != currentBoot) emptyList()
    else {
      val array = JSONArray(p.getString("rules", "[]") ?: "[]")
      (0 until minOf(array.length(), MAX_RULES)).mapNotNull { i ->
        val o = array.getJSONObject(i)
        val id = o.getString("id")
        val label = o.getString("label")
        val threshold = o.optInt("batteryBelow", -1).takeIf { it in 1..100 }
        if (runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false) &&
          AiPolicy.validReminder(1, label)
        ) ReminderRule(id, label, o.getLong("due"), o.optBoolean("daily"), threshold) else null
      }.distinctBy { it.id }
    }
  } catch (_: Exception) { emptyList() }

  private fun save(context: Context, rules: List<ReminderRule>): Boolean {
    val currentBoot = boot(context)
    if (currentBoot < 0) return false
    val array = JSONArray()
    rules.forEach {
      array.put(JSONObject().put("id", it.id).put("label", it.label).put("due", it.due)
        .put("daily", it.daily).put("batteryBelow", it.batteryBelow ?: -1))
    }
    return prefs(context).edit().putInt("boot", currentBoot).putString("rules", array.toString()).commit()
  }

  private fun arm(context: Context, rule: ReminderRule) {
    val alarm = pending(context, rule.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: error("No alarm")
    context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
      AlarmManager.ELAPSED_REALTIME_WAKEUP, rule.due, alarm)
  }

  private fun disarm(context: Context, id: String) {
    pending(context, id, PendingIntent.FLAG_NO_CREATE)?.let {
      context.getSystemService(AlarmManager::class.java).cancel(it)
      it.cancel()
    }
  }

  fun schedule(context: Context, minutes: Int, label: String, daily: Boolean = false, batteryBelow: Int? = null): Boolean {
    if (!allowed(context) || !AiPolicy.validReminder(minutes, label) ||
      (batteryBelow != null && batteryBelow !in 1..100)) return false
    return try {
      val current = list(context)
      if (current.size >= MAX_RULES) return false
      val rule = ReminderRule(UUID.randomUUID().toString(), label,
        SystemClock.elapsedRealtime() + minutes * 60_000L, daily, batteryBelow)
      if (!save(context, current + rule)) return false
      try { arm(context, rule); true } catch (_: RuntimeException) {
        save(context, current)
        runCatching { disarm(context, rule.id) }
        false
      }
    } catch (_: RuntimeException) { false }
  }

  fun cancel(context: Context, id: String): Boolean = try {
    val current = list(context)
    if (current.none { it.id == id }) false
    else {
      // Remove authority first; a late broadcast can no longer act.
      if (!save(context, current.filterNot { it.id == id })) false
      else { disarm(context, id); true }
    }
  } catch (_: RuntimeException) { false }

  fun receive(context: Context, intent: Intent) {
    if (intent.action != ACTION || intent.data?.scheme != "hyperos-ai" ||
      intent.data?.authority != "reminder") return
    val id = intent.data?.lastPathSegment ?: return
    val current = list(context)
    val rule = current.firstOrNull { it.id == id } ?: return
    val now = SystemClock.elapsedRealtime()
    // Android may deliver late. Never execute early or replay stale duplicate broadcasts.
    if (now < rule.due) return
    val remaining = current.filterNot { it.id == id }
    if (rule.daily && allowed(context)) {
      val next = rule.copy(due = now + DAY)
      if (!save(context, remaining + next)) return
      try { arm(context, next) } catch (_: RuntimeException) { save(context, remaining) }
    } else {
      if (!save(context, remaining)) return
      disarm(context, id)
    }
    if (!allowed(context)) return
    val threshold = rule.batteryBelow
    if (threshold != null) {
      val percentage = context.getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
      if (percentage !in 0..100 || percentage >= threshold) return
    }
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "AI reminders", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(context, 81, Intent(context, AssistantActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    manager.notify(rule.id, 80, NotificationCompat.Builder(context, CHANNEL)
      .setSmallIcon(com.hyperosplus.app.R.drawable.ic_quick_tools)
      .setContentTitle("HyperOS AI · Nhắc việc").setContentText(rule.label)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setContentIntent(open).setAutoCancel(true).build())
  }
}

class ReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    runCatching { Reminders.receive(context, intent) }
  }
}
