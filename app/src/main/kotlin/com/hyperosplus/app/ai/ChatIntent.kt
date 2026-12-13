package com.hyperosplus.app.ai

internal object ChatIntent {
  private val video = Regex("(?i)^\\s*(?:tìm(?: kiếm)?(?: video| clip)?(?: về)?|search(?: for)?)\\s+(.+?)\\s+(?:trên|on)\\s+(?:morphe|youtube)[.!?]?\\s*$")
  private val videoPrefix = Regex("(?i)^\\s*(?:tìm(?: kiếm)?|search)\\s+(?:trên\\s+)?(?:morphe|youtube)\\s*[:：]\\s*(.+?)\\s*$")
  private val native = Regex("(?i)^\\s*(?:hãy\\s+|giúp tôi\\s+|giúp mình\\s+)?(?:nhắc (?:tôi|mình|việc)|đặt (?:nhắc việc|lịch)|tạo (?:lịch|sự kiện|nhắc việc)|thêm (?:lịch|sự kiện)|mở (?:ứng dụng|app|cài đặt)|soạn (?:sms|tin nhắn sms)|gọi (?:số|điện thoại))\\b")
  fun videoQuery(value:String):String? =
    (video.matchEntire(value) ?: videoPrefix.matchEntire(value))?.groupValues?.get(1)?.trim()?.takeIf(AgentPolicyBridge::valid)
  fun nativeAction(value:String)=native.containsMatchIn(value)
  fun capture(value:String)=value.trim().lowercase(java.util.Locale.ROOT) in setOf("chụp màn hình","chụp ảnh màn hình","capture screen","screenshot")
  fun localSearch(value:String)=value.trim().lowercase(java.util.Locale.ROOT).startsWith("tìm trên máy:")
  private object AgentPolicyBridge { fun valid(value:String)=com.hyperosplus.app.agent.AgentPolicy.validQuery(value) }
}
