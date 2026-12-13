package com.hyperosplus.app.assist

internal object ContextPolicy {
  const val MAX_TEXT = 4000
  val apps = mapOf(
    "com.google.android.gm" to "Gmail",
    "com.microsoft.office.outlook" to "Outlook",
    "com.microsoft.teams" to "Teams",
    "com.zing.zalo" to "Zalo",
    "com.android.chrome" to "Chrome",
    "com.google.android.apps.maps" to "Google Maps",
    "app.morphe.android.youtube" to "Morphe",
    "com.zhiliaoapp.musically" to "TikTok",
    "com.facebook.katana" to "Facebook",
    "com.twitter.android" to "X",
  )
  private val secret = Regex("(?i)(password|passcode|one.time password|verification code|security code|\\botp\\b|seed phrase|private key|recovery phrase|mật khẩu|mã xác (minh|thực)|mã khôi phục|thanh toán|chuyển tiền|internet banking|wallet address|bank account|crypto wallet|credit card)")
  fun permits(pkg: String?) = pkg != null && pkg in apps
  fun sensitive(text: String) = secret.containsMatchIn(text)
  fun actionLabels(pkg: String): List<String> = if (pkg in setOf("com.google.android.gm", "com.microsoft.office.outlook", "com.microsoft.teams", "com.zing.zalo"))
    listOf("Dịch", "Tóm tắt", "Soạn trả lời")
    else listOf("Dịch", "Tóm tắt", "Giải thích")
  fun instruction(label: String): String? = when (label) {
    "Dịch" -> "Dịch nội dung sang tiếng Việt tự nhiên, giữ nguyên ý."
    "Tóm tắt" -> "Tóm tắt ngắn bằng tiếng Việt, nêu ý chính và việc cần chú ý nếu có."
    "Soạn trả lời" -> "Soạn bản nháp trả lời ngắn, lịch sự bằng tiếng Anh, không bịa cam kết."
    "Giải thích" -> "Giải thích ngắn gọn nội dung bằng tiếng Việt."
    else -> null
  }
}
