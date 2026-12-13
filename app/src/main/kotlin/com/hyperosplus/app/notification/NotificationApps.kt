package com.hyperosplus.app.notification

/** Fixed, user-selectable package identifiers; never inferred from notification contents. */
object NotificationApps {
  val labels: Map<String, String> = linkedMapOf(
    "com.zing.zalo" to "Zalo",
    "com.facebook.orca" to "Messenger",
    "com.whatsapp" to "WhatsApp",
    "org.telegram.messenger" to "Telegram",
    "com.google.android.apps.messaging" to "Messages",
    "com.android.mms" to "SMS",
  )
}

/** Bounded, session-local deduplication. Updates to an existing key do not re-alert. */
internal class NotificationDeduplicator(private val limit: Int = 512) {
  private val keys = HashSet<String>()
  fun clear() = keys.clear()
  fun forget(key: String) { keys.remove(key) }
  fun rememberNew(key: String): Boolean {
    if (key in keys || keys.size >= limit) return false
    return keys.add(key)
  }
}
