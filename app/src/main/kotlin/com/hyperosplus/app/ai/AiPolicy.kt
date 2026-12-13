package com.hyperosplus.app.ai

import java.net.URI

internal object AiPolicy {
  const val MAX_TEXT = 24_000
  const val MAX_IMAGE_BYTES = 4_000_000
  const val MAX_AUDIO_SECONDS = 30
  const val MAX_REPLY_BYTES = 1_000_000
  const val DEFAULT_ENDPOINT = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1"
  private val workspace = Regex("[a-z0-9-]{1,80}\\.ap-southeast-1\\.maas\\.aliyuncs\\.com")
  private val model = Regex("[A-Za-z0-9._/-]{1,100}")

  fun endpoint(base: String): String? = try {
    val uri = URI(base.trim())
    val host = uri.host.orEmpty()
    if (uri.scheme != "https" || uri.userInfo != null || uri.port != -1 ||
      uri.rawQuery != null || uri.rawFragment != null ||
      (host != "dashscope-intl.aliyuncs.com" && !workspace.matches(host)) ||
      uri.rawPath.trimEnd('/') != "/compatible-mode/v1"
    ) null else "https://$host/compatible-mode/v1/chat/completions"
  } catch (_: Exception) { null }

  fun validModel(value: String) = model.matches(value)
  fun validKey(value: String) = value.length in 12..512 && value.all { it.code in 33..126 }

  val settings = linkedMapOf(
    "wifi" to "android.settings.WIFI_SETTINGS",
    "bluetooth" to "android.settings.BLUETOOTH_SETTINGS",
    "display" to "android.settings.DISPLAY_SETTINGS",
    "sound" to "android.settings.SOUND_SETTINGS",
    "battery" to "android.settings.BATTERY_SAVER_SETTINGS",
    "apps" to "android.settings.APPLICATION_SETTINGS",
  )

  fun validPhone(number: String) = Regex("\\+?[0-9]{3,18}").matches(number)

  fun validCalendar(start: String, end: String): Boolean = try {
    val parsedStart = java.time.OffsetDateTime.parse(start)
    val parsedEnd = java.time.OffsetDateTime.parse(end)
    require(parsedStart.year in 2000..2100 && parsedEnd.year in 2000..2100)
    val from = parsedStart.toInstant()
    val to = parsedEnd.toInstant()
    val minutes = java.time.Duration.between(from, to).toMinutes()
    to > from && minutes in 1..10080
  } catch (_: Exception) { false }

  fun validReminder(minutes: Int, label: String) =
    minutes in 1..1440 && label.isNotBlank() && label.length <= 160 &&
      label.none { it.isISOControl() }
}
