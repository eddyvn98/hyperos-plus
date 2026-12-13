package com.hyperosplus.app.context

internal object ContextPolicy {
  val apps = linkedMapOf(
    "com.google.android.gm" to "Gmail",
    "com.microsoft.office.outlook" to "Outlook",
    "com.microsoft.teams" to "Teams",
    "com.zing.zalo" to "Zalo",
  )
  const val MAX_TEXT = 5000
  private val sensitive = Regex("(?i)(password|passcode|verification code|security code|one.time password|\\botp\\b|mật khẩu|mã xác (minh|thực)|mã pin|seed phrase|private key|sign in|đăng nhập|payment|thanh toán|bank account|credit card)")
  fun allowed(pkg: String?, enabled: Set<String>) = pkg != null && pkg in apps && pkg in enabled
  fun sensitive(value: String) = sensitive.containsMatchIn(value)
  fun screenshotMetadata(path: String, name: String, dateAddedSeconds: Long, nowSeconds: Long): Boolean {
    val normalized = path.trim('/').lowercase()
    return normalized in setOf("pictures/screenshots", "dcim/screenshots") &&
      name.lowercase().startsWith("screenshot") &&
      name.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp") &&
      nowSeconds - dateAddedSeconds in 0..20
  }
}
