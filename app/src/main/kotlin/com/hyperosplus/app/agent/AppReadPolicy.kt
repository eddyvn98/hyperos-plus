package com.hyperosplus.app.agent

import java.util.Locale

internal object AppReadPolicy {
  val apps=linkedMapOf(
    "com.google.android.gm" to "Gmail",
    "com.microsoft.office.outlook" to "Outlook",
    "com.microsoft.teams" to "Teams",
    "com.zing.zalo" to "Zalo",
    "com.android.chrome" to "Chrome",
    "com.google.android.apps.maps" to "Google Maps",
    "app.morphe.android.youtube" to "Morphe",
    "com.zhiliaoapp.musically" to "TikTok",
    "com.facebook.katana" to "Facebook",
    "com.twitter.android" to "X"
  )
  val MAX_APPS get()=apps.size
  const val MAX_TEXT=3500
  const val MAX_SCROLL_PAGES=6
  fun pages(request:String):Int=if(Regex("(?i)(cuộn|cuon|scroll|nhiều màn hình|nhiều trang|multiple screens)").containsMatchIn(request.lowercase(Locale.ROOT)))MAX_SCROLL_PAGES else 1
  private val action=Regex("(?i)(đọc|tóm tắt|kiểm tra|xem|read|summarize|inspect)")
  private val context=Regex("(?i)(màn hình|hộp thư|tin nhắn|email|mail|hội thoại|thông báo|trong app|trong ứng dụng|screen|inbox|messages|notifications)")
  private val forbidden=Regex("(?i)(mật khẩu|đăng nhập|otp|mã xác thực|chuyển tiền|thanh toán|gửi (mail|email|tin nhắn)|xóa|xoá|delete|send|purchase|bank|wallet|crypto)")
  fun targets(request:String):List<String>{
    val normalized=request.lowercase(Locale.ROOT)
    if(request.length !in 1..1500 || !action.containsMatchIn(normalized)||!context.containsMatchIn(normalized)||forbidden.containsMatchIn(normalized))return emptyList()
    return apps.mapNotNull{(pkg,name)->
      val match=if(name=="X")Regex("(?i)(\\bTwitter\\b|\\bapp X\\b|\\bứng dụng X\\b)").find(request)
        else Regex("(?i)(?<![\\p{L}\\p{N}])"+Regex.escape(name.lowercase(Locale.ROOT))+"(?![\\p{L}\\p{N}])").find(normalized)
      match?.let{pkg to it.range.first}
    }.sortedBy{it.second}.map{it.first}
  }
  fun permitted(pkg:String?)=pkg!=null&&pkg in apps
}
