package com.hyperosplus.app.media

import java.net.URI
import java.util.Locale

internal object MediaPolicy {
  const val MAX_BYTES = 80L * 1024 * 1024
  const val MAX_DURATION_MS = 600_000L
  const val FRAME_INTERVAL_MS = 8_000L
  const val AUDIO_CHUNK_SECONDS = 28
  const val MAX_FRAMES = 75
  const val MAX_AUDIO_CHUNKS = 22
  const val MAX_REPORT = 24_000
  const val MAX_TASKS = 3
  private val allowed = setOf("tiktok.com","www.tiktok.com","m.tiktok.com","vm.tiktok.com","vt.tiktok.com",
    "facebook.com","www.facebook.com","m.facebook.com","fb.watch","x.com","www.x.com","twitter.com","www.twitter.com",
    "youtube.com","www.youtube.com","m.youtube.com","youtu.be")
  private val url = Regex("https://[^\\s<>\\[\\]\\\"']+",RegexOption.IGNORE_CASE)
  fun publicVideoUrl(value: String): String? = try {
    val candidate=value.trim().trimEnd('.',',',')',';','!')
    val uri=URI(candidate)
    val host=uri.host?.lowercase(Locale.ROOT).orEmpty()
    val path=uri.path.orEmpty()
    val isVideo=when(host){
      "x.com","www.x.com","twitter.com","www.twitter.com" -> Regex("^/[^/]+/status/[0-9]+(?:/.*)?$").matches(path) || Regex("^/i/web/status/[0-9]+$").matches(path)
      "youtube.com","www.youtube.com","m.youtube.com" -> (path=="/watch" && uri.rawQuery?.contains(Regex("(^|&)v=[A-Za-z0-9_-]{6,}"))==true) || path.startsWith("/shorts/")
      "youtu.be","vm.tiktok.com","vt.tiktok.com","fb.watch" -> path.length>1
      "tiktok.com","www.tiktok.com","m.tiktok.com" -> path.contains("/video/") || path.startsWith("/t/")
      else -> path.contains("/reel/") || path.contains("/reels/") || path.contains("/videos/") || path.startsWith("/share/") || path=="/watch" || path=="/watch/"
    }
    candidate.takeIf { candidate.length<=1500 && uri.scheme.equals("https",true) && uri.userInfo==null &&
      uri.port in setOf(-1,443) && host in allowed && isVideo &&
      uri.rawFragment==null && !Regex("(?i)(?:^|&)(token|access_token|auth|session|key|signature|sig|password)=").containsMatchIn(uri.rawQuery.orEmpty()) }
  } catch (_:Exception){null}
  fun linkIn(prompt:String):String? = url.findAll(prompt).mapNotNull { publicVideoUrl(it.value) }.distinct().toList().singleOrNull()
  fun fromPrompt(prompt:String):String? {
    val link=linkIn(prompt) ?: return null
    val rest=prompt.replace(link,"").trim().trim('.','!','?')
    return link.takeIf { rest.isBlank() || Regex("(?i)(video|clip|reel|xem|phân tích|tóm tắt|giải thích|chép lời|transcript|analy[sz]e|summari[sz]e|watch|đọc nội dung|nội dung)").containsMatchIn(rest) }
  }
  fun frameTimes(durationMs:Long):List<Long> {
    require(durationMs in 1..MAX_DURATION_MS)
    return generateSequence(minOf(1000L,durationMs-1)){ it+FRAME_INTERVAL_MS }
      .takeWhile { it<durationMs }.take(MAX_FRAMES).toList()
  }
  fun clock(ms:Long):String = "%02d:%02d".format(Locale.ROOT,ms/60000,(ms/1000)%60)
}
