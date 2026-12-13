package com.hyperosplus.app.inbox

internal object InboxPolicy {
  val sources = linkedMapOf(
    "com.google.android.gm" to "Gmail",
    "com.microsoft.office.outlook" to "Outlook",
    "com.microsoft.teams" to "Teams",
    "com.zing.zalo" to "Zalo",
  )
  private val sensitive = Regex("(?i)(one[ -]?time password|verification code|security code|passcode|password|mật khẩu|mã xác (minh|thực)|mã otp|\\botp\\b|recovery code|seed phrase|private key|mã khôi phục)")
  private val priority = Regex("(?i)(urgent|asap|deadline|due (today|tomorrow)|action required|please review|meeting|approval|khẩn|gấp|hạn chót|hôm nay|ngày mai|cuộc họp|phê duyệt|kiểm tra bản vẽ)")
  fun allowed(pkg: String, selected: Set<String>, title: String, body: String): Boolean =
    pkg in sources && pkg in selected && body.isNotBlank() &&
      title.length <= 180 && body.length <= 2400 && !sensitive.containsMatchIn("$title $body")
  fun important(title: String, body: String) = priority.containsMatchIn("$title $body")
  fun validDraft(value: String) = value.isNotBlank() && value.length <= 2400 && '\u0000' !in value
}
