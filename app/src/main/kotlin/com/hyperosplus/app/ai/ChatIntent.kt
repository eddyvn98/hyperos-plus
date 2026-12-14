package com.hyperosplus.app.ai

internal object ChatIntent {
  private val video = Regex("(?i)^\\s*(?:tìm(?: kiếm)?(?: video| clip)?(?: về)?|search(?: for)?)\\s+(.+?)\\s+(?:trên|on)\\s+(?:morphe|youtube)[.!?]?\\s*$")
  private val videoPrefix = Regex("(?i)^\\s*(?:tìm(?: kiếm)?|search)\\s+(?:trên\\s+)?(?:morphe|youtube)\\s*[:：]\\s*(.+?)\\s*$")
  private val native = Regex("(?i)(?:nhắc (?:tôi|mình|việc|giúp)|đặt (?:nhắc việc|lịch|báo thức|hẹn giờ|alarm)|tạo (?:lịch|sự kiện|nhắc việc|mail|email|gmail)|thêm (?:lịch|sự kiện)|mở (?:ứng dụng|app|cài đặt|giúp|cho|hộ)|soạn (?:sms|tin nhắn|mail|email|gmail|thư)|gửi (?:sms|mail|email|gmail|thư)|gọi (?:số|điện thoại|cho)|tìm (?:trên|video|clip)|vào (?:app|ứng dụng))\\b")
  fun videoQuery(value:String):String? =
    (video.matchEntire(value) ?: videoPrefix.matchEntire(value))?.groupValues?.get(1)?.trim()?.takeIf(AgentPolicyBridge::valid)
  fun nativeAction(value:String)=native.containsMatchIn(value)
  fun capture(value:String)=value.trim().lowercase(java.util.Locale.ROOT) in setOf("chụp màn hình","chụp ảnh màn hình","capture screen","screenshot")
  fun localSearch(value:String)=value.trim().lowercase(java.util.Locale.ROOT).startsWith("tìm trên máy:")
  private object AgentPolicyBridge { fun valid(value:String)=com.hyperosplus.app.agent.AgentPolicy.validQuery(value) }
}
