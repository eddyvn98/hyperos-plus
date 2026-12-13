package com.hyperosplus.app.ai

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import java.util.Locale

internal enum class ProactiveKind(val label:String,val needsAi:Boolean){
  AI_REPORT("Báo cáo AI",true),WEB_REPORT("Bản tin web",true),
  PAGE_CHANGE("Theo dõi thay đổi trang",false),KEYWORD("Theo dõi từ khóa trên trang",false)
}
internal enum class ProactivePhase{ SCHEDULED,RUNNING,PAUSED,UNCERTAIN,COMPLETE }
internal data class ProactiveReport(val runId:String,val at:Long,val ok:Boolean,val text:String,val tokens:Int?=null)
internal data class ProactiveRule(
  val id:String=UUID.randomUUID().toString(),val title:String,val kind:ProactiveKind,
  val prompt:String="",val url:String="",val keyword:String="",val intervalMinutes:Int=0,
  val maxRuns:Int=1,val nextAt:Long,val binding:String="",val model:String="",
  val phase:ProactivePhase=ProactivePhase.SCHEDULED,val attempts:Int=0,
  val runId:String="",val startedAt:Long=0,val baseline:String="",val lastMatch:Boolean?=null,
  val reports:List<ProactiveReport> = emptyList(),val pendingAlert:String=""
)
internal data class ProactiveOutcome(val text:String,val alert:Boolean,val baseline:String="",val match:Boolean?=null,val tokens:Int?=null)
internal object ProactivePolicy{
  const val MIN_INTERVAL=15
  const val MAX_RUNS=365
  const val STALE_MS=20*60_000L
  const val MAX_REPORT=12_000
  const val MAX_RULES=100
  fun hash(value:String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    .joinToString(""){"%02x".format(it.toInt() and 255)}
  private fun uuid(s:String)=runCatching{UUID.fromString(s).toString()==s}.getOrDefault(false)
  fun validate(r:ProactiveRule){
    require(uuid(r.id)&&r.title.isNotBlank()&&r.title.length<=100&&r.title.none{it.isISOControl()})
    require(r.intervalMinutes==0&&r.maxRuns==1||r.intervalMinutes in MIN_INTERVAL..525600&&r.maxRuns in 1..MAX_RUNS)
    require(r.attempts in 0..r.maxRuns&&r.nextAt>0&&r.startedAt>=0)
    require(r.phase!=ProactivePhase.RUNNING||uuid(r.runId)&&r.startedAt>0)
    require(r.phase==ProactivePhase.RUNNING||r.runId.isEmpty()&&r.startedAt==0L)
    require(r.baseline.isEmpty()||r.baseline.matches(Regex("[0-9a-f]{64}")))
    require(r.reports.size<=10&&r.reports.all{uuid(it.runId)&&it.at>0&&it.text.length<=MAX_REPORT&&(it.tokens==null||it.tokens>=0)})
    require(r.pendingAlert.isEmpty()||r.reports.any{it.runId==r.pendingAlert})
    if(r.kind.needsAi){
      require(r.prompt.length in 1..6000&&com.hyperosplus.app.memory.MemoryPolicy.safe(r.prompt))
      require(r.binding.matches(Regex("[0-9a-f]{64}"))&&AiPolicy.validModel(r.model))
      require(r.url.isEmpty()&&r.keyword.isEmpty())
      if(r.kind==ProactiveKind.WEB_REPORT)require(WebResearchPolicy.allowed(r.prompt)&&r.model in WebResearchPolicy.supported)
    }else{
      require(r.prompt.isEmpty()&&r.binding.isEmpty()&&r.model.isEmpty())
      val u=PublicPageBrowser.validated(r.url)?:error("public HTTPS required")
      require(u.toString()==r.url&&u.query==null&&u.fragment==null)
      if(r.kind==ProactiveKind.KEYWORD)require(r.keyword.length in 1..160&&com.hyperosplus.app.memory.MemoryPolicy.safe(r.keyword))
      else require(r.keyword.isEmpty())
    }
  }
  fun claim(r:ProactiveRule,now:Long,runId:String=UUID.randomUUID().toString()):ProactiveRule?{
    if(r.phase!=ProactivePhase.SCHEDULED||r.nextAt>now||r.attempts>=r.maxRuns)return null
    require(uuid(runId))
    return r.copy(phase=ProactivePhase.RUNNING,attempts=r.attempts+1,runId=runId,startedAt=now)
  }
  fun finish(r:ProactiveRule,runId:String,now:Long,outcome:ProactiveOutcome?,failure:String=""):ProactiveRule?{
    if(r.phase!=ProactivePhase.RUNNING||r.runId!=runId)return null
    val report=ProactiveReport(runId,now,outcome!=null,(outcome?.text?:failure).take(MAX_REPORT),outcome?.tokens)
    // Uncertain or failed calls consume an attempt and pause the rule. No automatic replay.
    val phase=when{
      outcome==null->ProactivePhase.UNCERTAIN
      r.attempts>=r.maxRuns||r.intervalMinutes==0->ProactivePhase.COMPLETE
      else->ProactivePhase.SCHEDULED
    }
    val reports=(r.reports+report).takeLast(10)
    val alert=if(outcome==null||outcome.alert)runId else r.pendingAlert.takeIf{key->reports.any{it.runId==key}}.orEmpty()
    return r.copy(phase=phase,runId="",startedAt=0,nextAt=if(phase==ProactivePhase.SCHEDULED)now+r.intervalMinutes*60_000L else r.nextAt,
      baseline=outcome?.baseline?.takeIf{it.isNotEmpty()}?:r.baseline,
      lastMatch=outcome?.match?:r.lastMatch,reports=reports,pendingAlert=alert)
  }
  fun stale(r:ProactiveRule,now:Long):ProactiveRule{
    if(r.phase!=ProactivePhase.RUNNING||now-r.startedAt<STALE_MS)return r
    return checkNotNull(finish(r,r.runId,now,null,"Tác vụ bị gián đoạn. Không rõ lời gọi trước đã hoàn tất hay tính phí. Không tự chạy lại."))
  }
  fun pause(r:ProactiveRule,now:Long):ProactiveRule{
    val interrupted=if(r.phase==ProactivePhase.RUNNING)checkNotNull(finish(r,r.runId,now,null,"Đã dừng quyền thực thi; lời gọi đang gửi có thể vẫn chạy hoặc tính phí.")) else r
    return interrupted.copy(phase=ProactivePhase.PAUSED,pendingAlert="")
  }
  fun resume(r:ProactiveRule,now:Long):ProactiveRule?{
    if(r.phase !in setOf(ProactivePhase.PAUSED,ProactivePhase.UNCERTAIN)||r.attempts>=r.maxRuns)return null
    return r.copy(phase=ProactivePhase.SCHEDULED,nextAt=now,pendingAlert="")
  }
  fun page(r:ProactiveRule,page:BrowserPage):ProactiveOutcome{
    require(r.kind in setOf(ProactiveKind.PAGE_CHANGE,ProactiveKind.KEYWORD))
    val text=page.text.replace(Regex("\\s+")," ").trim()
    require(text.isNotBlank())
    val hash=hash(text)
    val source="\nNguồn: "+page.url+(if(page.truncated)"\nChỉ kiểm tra phần văn bản đọc được; trang dài đã bị rút gọn." else "")
    if(r.kind==ProactiveKind.PAGE_CHANGE){
      val changed=r.baseline.isNotEmpty()&&r.baseline!=hash
      val note=when{r.baseline.isEmpty()->"Đã thiết lập mốc theo dõi.";changed->"Văn bản trang đã thay đổi so với lần trước.";else->"Chưa phát hiện thay đổi trong phần văn bản đã đọc."}
      return ProactiveOutcome(note+source,changed,hash)
    }
    val matched=text.lowercase(Locale.ROOT).contains(r.keyword.lowercase(Locale.ROOT))
    return ProactiveOutcome((if(matched)"Đã thấy từ khóa: " else "Chưa thấy từ khóa: ")+r.keyword+source,matched&&r.lastMatch!=true,hash,matched)
  }
  fun encode(r:ProactiveRule):String{
    validate(r)
    return JSONObject().put("version",1).put("id",r.id).put("title",r.title).put("kind",r.kind.name)
      .put("prompt",r.prompt).put("url",r.url).put("keyword",r.keyword).put("interval",r.intervalMinutes)
      .put("maxRuns",r.maxRuns).put("nextAt",r.nextAt).put("binding",r.binding).put("model",r.model)
      .put("phase",r.phase.name).put("attempts",r.attempts).put("runId",r.runId).put("startedAt",r.startedAt)
      .put("baseline",r.baseline).put("lastMatch",r.lastMatch?:JSONObject.NULL).put("pendingAlert",r.pendingAlert)
      .put("reports",JSONArray(r.reports.map{p->JSONObject().put("runId",p.runId).put("at",p.at).put("ok",p.ok)
        .put("text",p.text).put("tokens",p.tokens?:JSONObject.NULL)})).toString().also{require(it.length<=750_000)}
  }
  fun decode(raw:String):ProactiveRule{
    require(raw.length<=750_000)
    val o=JSONObject(raw);require(o.getInt("version")==1)
    val a=o.getJSONArray("reports");require(a.length()<=10)
    val r=ProactiveRule(id=o.getString("id"),title=o.getString("title"),kind=ProactiveKind.valueOf(o.getString("kind")),
      prompt=o.getString("prompt"),url=o.getString("url"),keyword=o.getString("keyword"),intervalMinutes=o.getInt("interval"),
      maxRuns=o.getInt("maxRuns"),nextAt=o.getLong("nextAt"),binding=o.getString("binding"),model=o.getString("model"),
      phase=ProactivePhase.valueOf(o.getString("phase")),attempts=o.getInt("attempts"),runId=o.getString("runId"),startedAt=o.getLong("startedAt"),
      baseline=o.getString("baseline"),lastMatch=if(o.isNull("lastMatch"))null else o.getBoolean("lastMatch"),
      reports=List(a.length()){i->val p=a.getJSONObject(i);ProactiveReport(p.getString("runId"),p.getLong("at"),p.getBoolean("ok"),p.getString("text"),
        if(p.isNull("tokens"))null else p.getInt("tokens"))},pendingAlert=o.getString("pendingAlert"))
    validate(r);return r
  }
}
