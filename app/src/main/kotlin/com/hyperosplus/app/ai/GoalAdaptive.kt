package com.hyperosplus.app.ai

import org.json.JSONObject
import org.json.JSONArray
import org.json.JSONTokener
import java.util.UUID

internal data class GoalAlternative(val engine:GoalEngine,val arg:String,val reason:String)
internal data class GoalReviewDecision(val summary:String,val gap:String="",val next:GoalAlternative?=null,val instruction:String="")
internal data class GoalRevision(
  val stepId:String,val before:GoalEngine,val beforeArg:String,val after:GoalEngine,val afterArg:String,
  val reason:String,val previous:String,val at:Long,val kind:String
)

/** Bounded adaptation of a previously approved goal, not a second execution engine. */
internal object GoalAdaptive{
  const val MAX_REVISIONS=3
  private val local=setOf(GoalEngine.ANALYZE,GoalEngine.SKILL,GoalEngine.GRAPH)
  private fun remaining(g:GoalRecord)=g.steps.count{it.phase!=GoalStepPhase.DONE}
  private fun validArg(engine:GoalEngine,arg:String,g:GoalRecord):Boolean=when(engine){
    GoalEngine.ANALYZE,GoalEngine.GRAPH->arg.isEmpty()
    GoalEngine.SKILL->GeneralSkill.entries.any{it.name==arg}
    GoalEngine.PAGE->g.web&&WebResearchPolicy.allowed(g.objective)&&arg in GoalPolicy.urls(g.objective)
    else->false
  }
  fun validateRevision(r:GoalRevision){
    require(r.stepId.matches(Regex("[a-z][a-z0-9_-]{0,23}")))
    require(r.kind in setOf("repair","review")&&r.reason.length in 1..500&&r.previous.length<=1200&&r.at>0)
    require(r.beforeArg.length<=1200&&r.afterArg.length<=1200)
    require(r.after in local||r.kind=="repair"&&r.after==GoalEngine.PAGE)
    require(if(r.kind=="review")r.before==GoalEngine.REVIEW else r.before in local||r.before==GoalEngine.PAGE)
  }
  private fun objectOf(raw:String,limit:Int):JSONObject{
    require(raw.length<=limit)
    val tok=JSONTokener(raw.trim())
    val o=tok.nextValue() as JSONObject
    require(tok.nextClean()=='\u0000')
    return o
  }
  private fun alternative(o:JSONObject):GoalAlternative{
    require(o.keys().asSequence().toSet()==setOf("engine","arg","reason"))
    val v=GoalAlternative(GoalEngine.valueOf(o.getString("engine")),o.getString("arg"),o.getString("reason").trim())
    require(v.reason.length in 1..500&&v.arg.length<=1200)
    return v
  }
  fun parseRepair(raw:String):GoalAlternative?{
    val o=objectOf(raw,4000)
    if(o.keys().asSequence().toSet()==setOf("stop")&&o.optBoolean("stop"))return null
    return alternative(o)
  }
  fun parseReview(raw:String):GoalReviewDecision{
    val o=objectOf(raw,14000)
    require(o.keys().asSequence().toSet()==setOf("summary","gap","next"))
    val summary=o.getString("summary").trim()
    val gap=o.getString("gap").trim()
    require(summary.length in 1..GoalPolicy.MAX_RESULT&&gap.length<=800)
    if(o.isNull("next"))return GoalReviewDecision(summary,gap)
    require(gap.isNotBlank())
    val n=o.getJSONObject("next")
    require(n.keys().asSequence().toSet()==setOf("engine","arg","reason","instruction"))
    val inst=n.getString("instruction").trim()
    require(inst.length in 1..1500)
    val a=alternative(JSONObject().put("engine",n.getString("engine")).put("arg",n.getString("arg")).put("reason",n.getString("reason")))
    return GoalReviewDecision(summary,gap,a,inst)
  }
  /** Only known terminal content failures, never network, timeout, auth, quota or unknown exceptions. */
  fun definiteFailure(s:GoalStep,e:Exception):Boolean{
    if(e !is AiFailure)return false
    val message=e.message.orEmpty()
    return when(s.engine){
      GoalEngine.PAGE->message in setOf("Trang web trả HTTP 404.","Trang web trả HTTP 410.",
        "Trang không có văn bản HTML đọc được; có thể cần JavaScript.",
        "Browser chỉ hỗ trợ HTML và văn bản công khai.","Trang không có nội dung.")
      GoalEngine.ANALYZE->message=="Model không trả nội dung. Thử model khác."
      GoalEngine.SKILL->message=="Kỹ năng chưa tạo được bản nháp."
      else->false
    }
  }
  fun canRepair(g:GoalRecord,s:GoalStep):Boolean=
    g.adaptive&&!g.paused&&s.phase==GoalStepPhase.RUNNING&&s.checkpoint.isEmpty()&&
      g.revisions.size<MAX_REVISIONS&&g.maxAttempts-g.attempts>=remaining(g)&&
      (s.engine in local||s.engine==GoalEngine.PAGE&&GoalPolicy.urls(g.objective).any{it!=s.arg})
  fun repairOptions(g:GoalRecord,s:GoalStep):List<Pair<GoalEngine,String>>{
    if(!canRepair(g,s))return emptyList()
    val options=if(s.engine==GoalEngine.PAGE)GoalPolicy.urls(g.objective).map{GoalEngine.PAGE to it}
    else listOf(GoalEngine.ANALYZE to "",GoalEngine.GRAPH to "")+GeneralSkill.entries.map{GoalEngine.SKILL to it.name}
    val tried=g.revisions.filter{it.kind=="repair"&&it.stepId==s.id}.map{it.before to it.beforeArg}.toSet()
    return options.filter{it!=(s.engine to s.arg)&&it !in tried&&validArg(it.first,it.second,g)}
  }
  fun repair(g:GoalRecord,run:String,a:GoalAlternative,failure:String,now:Long):GoalRecord?{
    val s=g.steps.firstOrNull{it.phase==GoalStepPhase.RUNNING&&it.runId==run}?:return null
    if((a.engine to a.arg) !in repairOptions(g,s))return null
    if(a.reason.isBlank()||a.reason.length>500)return null
    val event=GoalRevision(s.id,s.engine,s.arg,a.engine,a.arg,a.reason,failure.take(1200),now,"repair")
    val next=s.copy(engine=a.engine,arg=a.arg,phase=GoalStepPhase.PENDING,runId="",started=0,result="")
    val updated=g.copy(steps=g.steps.map{if(it.id==s.id)next else it},revisions=g.revisions+event,updated=now,alert=false)
    GoalPolicy.validate(updated)
    return updated
  }
  /** The reviewer can insert one local follow-up and run the same final review again.
   * It cannot remove completed steps, change the objective, approve external actions or increase the budget. */
  fun review(g:GoalRecord,run:String,d:GoalReviewDecision,now:Long):GoalRecord?{
    val s=g.steps.firstOrNull{it.phase==GoalStepPhase.RUNNING&&it.runId==run&&it.engine==GoalEngine.REVIEW}?:return null
    val a=d.next
    val previous=g.steps.dropLast(1)
    val available=g.adaptive&&!g.paused&&g.revisions.size<MAX_REVISIONS&&g.steps.size<GoalPolicy.MAX_STEPS&&
      g.maxAttempts-g.attempts>=2&&a!=null&&a.engine in local&&validArg(a.engine,a.arg,g)&&
      d.instruction.isNotBlank()&&d.instruction.length<=1500&&a.reason.isNotBlank()&&a.reason.length<=500&&d.gap.isNotBlank()&&
      previous.none{SessionRecall.normalize(it.instruction).trim()==SessionRecall.normalize(d.instruction).trim()}
    if(available&&a!=null){
      val id="extra_"+UUID.randomUUID().toString().replace("-","").take(12)
      val step=GoalStep(id,a.engine,d.instruction,previous.map{it.id},a.arg)
      val review=s.copy(phase=GoalStepPhase.PENDING,dependencies=previous.map{it.id}+id,result="",runId="",started=0)
      val priorReview=("Thiếu sót: "+d.gap+"\nNhận xét trước: "+d.summary).take(1200)
      val event=GoalRevision(id,GoalEngine.REVIEW,"",a.engine,a.arg,a.reason,priorReview,now,"review")
      val updated=g.copy(steps=previous+step+review,revisions=g.revisions+event,updated=now,alert=false)
      GoalPolicy.validate(updated)
      return updated
    }
    val suffix=buildString{
      if(d.gap.isNotBlank())append("\n\nĐiểm chưa đáp ứng (đánh giá AI): ").append(d.gap)
      if(a!=null)append("\nChưa thực hiện bổ sung: ngoài phạm vi, trùng bước hoặc không còn ngân sách.")
      else if(d.gap.isNotBlank())append("\nCần người dùng kiểm tra phần còn thiếu.")
    }
    val room=GoalPolicy.MAX_RESULT-suffix.length
    val summary=if(d.summary.length<=room)d.summary else d.summary.take(room-40)+"\n[Kết quả đã rút gọn]"
    val bounded=summary+suffix
    return GoalPolicy.finish(g,run,bounded,true,now)
  }
  suspend fun proposeRepair(cfg:AiConfig,g:GoalRecord,s:GoalStep,failure:String):GoalAlternative?{
    val options=repairOptions(g,s)
    if(options.isEmpty())return null
    val data=JSONArray(options.map{(engine,arg)->JSONObject().put("engine",engine.name).put("arg",arg)})
    val system="Bạn chỉ đề xuất phương án thay thế cho bước thất bại. Giữ nguyên mục đích bước, không tự thực hiện, không bịa dữ liệu thiếu. Chỉ chọn chính xác một cặp engine/arg đã cho. Nếu không thể đạt mục đích bằng các lựa chọn này, trả {\"stop\":true}. Nếu có thể, trả JSON {\"engine\":\"...\",\"arg\":\"...\",\"reason\":\"...\"}. Không markdown. Danh mục: "+data.toString()
    val task="Mục tiêu: "+g.objective+"\nBước: "+s.instruction+"\nLỗi xác định: "+failure.take(300)+"\nDữ liệu phụ thuộc:\n"+GoalPolicy.context(g,s)
    return parseRepair(DashScopeClient.chat(cfg,task,system=system).text)
  }
  fun reviewPrompt(g:GoalRecord):String{
    val remaining=(g.maxAttempts-g.attempts).coerceAtLeast(0)
    return "Trả JSON đúng schema {\"summary\":\"kết quả và đánh giá đầy đủ\",\"gap\":\"thiếu sót cụ thể hoặc rỗng\",\"next\":null} hoặc next là {\"engine\":\"ANALYZE|SKILL|GRAPH\",\"arg\":\"\",\"reason\":\"lý do\",\"instruction\":\"bước bổ sung cụ thể\"}. Chỉ đề xuất bổ sung nếu thực sự giải quyết được thiếu sót bằng dữ liệu hiện có; không tự đọc web, không MCP, không điện thoại, không giả định có bằng chứng mới. SKILL arg là ANALYSIS/WRITING/DEBUG/PLAN/COMPARE; các engine khác arg rỗng. Nếu không thể giải quyết, nêu thiếu sót và next:null. Lượt còn: "+remaining+". Đánh giá chỉ là nhận xét model, không phải kiểm chứng độc lập."
  }
  fun encodeRevision(r:GoalRevision)=JSONObject().put("step",r.stepId).put("before",r.before.name).put("beforeArg",r.beforeArg)
    .put("after",r.after.name).put("afterArg",r.afterArg).put("reason",r.reason).put("previous",r.previous).put("at",r.at).put("kind",r.kind)
  fun decodeRevision(o:JSONObject)=GoalRevision(o.getString("step"),GoalEngine.valueOf(o.getString("before")),o.getString("beforeArg"),
    GoalEngine.valueOf(o.getString("after")),o.getString("afterArg"),o.getString("reason"),o.getString("previous"),o.getLong("at"),o.getString("kind")).also(::validateRevision)
}
