package com.hyperosplus.app.ai

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

internal enum class GoalEngine(val label:String){
  PAGE("Browser"),ANALYZE("Phân tích"),SKILL("Kỹ năng"),GRAPH("Agent Graph"),
  MCP("MCP · cần duyệt"),DEVICE("Computer Use · cần duyệt"),REVIEW("Tổng hợp và phản biện");
  val handoff get()=this==MCP||this==DEVICE
}
internal enum class GoalStepPhase{ PENDING,RUNNING,WAITING,BLOCKED,DONE }
internal data class GoalStep(val id:String,val engine:GoalEngine,val instruction:String,
  val dependencies:List<String>,val arg:String="",val phase:GoalStepPhase=GoalStepPhase.PENDING,
  val result:String="",val checkpoint:String="",val runId:String="",val started:Long=0)
internal data class GoalRecord(val id:String=UUID.randomUUID().toString(),val objective:String,val binding:String,
  val model:String,val web:Boolean,val maxAttempts:Int,val steps:List<GoalStep>,val attempts:Int=0,
  val paused:Boolean=false,val alert:Boolean=false,val updated:Long=System.currentTimeMillis(),
  val adaptive:Boolean=false,val revisions:List<GoalRevision> = emptyList()){
  val complete get()=steps.all{it.phase==GoalStepPhase.DONE}
  val ready get()=!paused&&!complete&&steps.none{it.phase in setOf(GoalStepPhase.RUNNING,GoalStepPhase.WAITING,GoalStepPhase.BLOCKED)}&&attempts<maxAttempts
}
internal object GoalPolicy{
  const val MAX_STEPS=8
  const val MAX_GOALS=30
  const val MAX_RESULT=6000
  const val STALE=20*60_000L
  private val id=Regex("[a-z][a-z0-9_-]{0,23}")
  private val prefix=Regex("(?iu)^\\s*(?:goal|mục tiêu dài hạn|dự án tự chủ)\\s*:\\s*")
  fun requested(text:String)=prefix.containsMatchIn(text)
  fun objective(text:String)=prefix.replaceFirst(text,"").trim()
  fun validObjective(s:String)=s.length in 1..3000&&com.hyperosplus.app.memory.MemoryPolicy.safe(s)
  fun urls(s:String)=Regex("https://[^\\s<>\"\\[\\]()]+").findAll(s).mapNotNull{
    PublicPageBrowser.validated(it.value.trimEnd('.',',',';',':'))?.toString()
  }.take(8).toSet()
  private fun uuid(s:String)=runCatching{UUID.fromString(s).toString()==s}.getOrDefault(false)
  fun validate(g:GoalRecord){
    require(uuid(g.id)&&validObjective(g.objective)&&g.binding.matches(Regex("[0-9a-f]{64}"))&&AiPolicy.validModel(g.model))
    require(g.steps.size in 2..MAX_STEPS&&g.maxAttempts in g.steps.size..(g.steps.size+8)&&g.attempts in 0..g.maxAttempts)
    require(g.steps.map{it.id}.distinct().size==g.steps.size&&g.updated>0)
    require(g.revisions.size<=GoalAdaptive.MAX_REVISIONS)
    g.revisions.forEach(GoalAdaptive::validateRevision)
    val prior=linkedSetOf<String>()
    g.steps.forEachIndexed{i,s->
      require(id.matches(s.id)&&s.instruction.length in 1..1500&&s.dependencies.distinct().size==s.dependencies.size&&s.dependencies.all{it in prior})
      require(s.result.length<=MAX_RESULT&&s.checkpoint.length<=AgentGraph.MAX_CHECKPOINT)
      require(s.engine==GoalEngine.GRAPH||s.engine==GoalEngine.SKILL||s.checkpoint.isEmpty())
      require(if(s.phase==GoalStepPhase.RUNNING)uuid(s.runId)&&s.started>0 else s.runId.isEmpty()&&s.started==0L)
      require(s.phase!=GoalStepPhase.WAITING||s.engine.handoff)
      if(s.phase!=GoalStepPhase.PENDING)require(s.dependencies.all{dep->g.steps.first{it.id==dep}.phase==GoalStepPhase.DONE})
      when(s.engine){
        GoalEngine.PAGE->require(g.web&&WebResearchPolicy.allowed(g.objective)&&s.arg in urls(g.objective))
        GoalEngine.SKILL->require(GeneralSkill.entries.any{it.name==s.arg})
        else->require(s.arg.isEmpty())
      }
      require((s.engine==GoalEngine.REVIEW)==(i==g.steps.lastIndex))
      if(s.engine==GoalEngine.REVIEW)require(s.dependencies.toSet()==prior)
      prior.add(s.id)
    }
    require(g.steps.count{it.phase in setOf(GoalStepPhase.RUNNING,GoalStepPhase.WAITING,GoalStepPhase.BLOCKED)}<=1)
  }
  fun parsePlan(raw:String,objective:String,web:Boolean,binding:String,model:String):GoalRecord{
    require(raw.length<=20000)
    val tok=JSONTokener(raw.trim());val o=tok.nextValue() as JSONObject
    require(tok.nextClean()=='\u0000'&&o.keys().asSequence().toSet()==setOf("steps"))
    val a=o.getJSONArray("steps");require(a.length() in 2..MAX_STEPS)
    val steps=List(a.length()){i->
      val s=a.getJSONObject(i);require(s.keys().asSequence().toSet()==setOf("id","engine","instruction","dependencies","arg"))
      val deps=s.getJSONArray("dependencies");require(deps.length()<=MAX_STEPS)
      GoalStep(s.getString("id"),GoalEngine.valueOf(s.getString("engine")),s.getString("instruction"),
        List(deps.length()){deps.getString(it)},s.getString("arg"))
    }
    return GoalRecord(objective=objective,binding=binding,model=model,web=web,maxAttempts=steps.size+2,steps=steps).also(::validate)
  }
  suspend fun plan(cfg:AiConfig,binding:String,objective:String,web:Boolean):GoalRecord{
    require(validObjective(objective))
    val system="Lập kế hoạch cho Mimi, không thực thi. Trả đúng JSON {\"steps\":[{\"id\":\"a\",\"engine\":\"ANALYZE\",\"instruction\":\"...\",\"dependencies\":[],\"arg\":\"\"},{\"id\":\"b\",\"engine\":\"REVIEW\",\"instruction\":\"...\",\"dependencies\":[\"a\"],\"arg\":\"\"}]}. 2–8 bước, id ASCII duy nhất, phụ thuộc chỉ bước đứng trước. REVIEW cuối phụ thuộc tất cả bước trước, tổng hợp và chỉ ra điểm chưa xác minh. Engine PAGE chỉ đọc URL chính xác người dùng đã cung cấp, arg URL; ANALYZE phân tích bằng model; SKILL arg là ANALYSIS/WRITING/DEBUG/PLAN/COMPARE; GRAPH dùng Agent Graph không web, chỉ dữ liệu mục tiêu; MCP và DEVICE là bước bàn giao yêu cầu người dùng duyệt riêng, không tự thực hiện. Không tạo hành động ngoài phạm vi, không tự gửi tin hay thanh toán. Không thêm URL ngoài danh sách. Các engine khác arg rỗng."
    val approved=if(web&&WebResearchPolicy.allowed(objective))urls(objective).joinToString(", ") else ""
    val reply=DashScopeClient.chat(cfg,objective,system=system+"\nURL cho phép: "+approved)
    return parsePlan(reply.text,objective,web,binding,cfg.textModel)
  }
  fun next(g:GoalRecord):GoalStep?=if(!g.ready)null else g.steps.firstOrNull{s->
    s.phase==GoalStepPhase.PENDING&&s.dependencies.all{d->g.steps.any{it.id==d&&it.phase==GoalStepPhase.DONE}}
  }
  private fun replace(g:GoalRecord,s:GoalStep,now:Long)=g.copy(steps=g.steps.map{if(it.id==s.id)s else it},updated=now)
  fun claim(g:GoalRecord,now:Long):GoalRecord?{
    val s=next(g)?:return null
    val next=if(s.engine.handoff)s.copy(phase=GoalStepPhase.WAITING) else s.copy(phase=GoalStepPhase.RUNNING,runId=UUID.randomUUID().toString(),started=now)
    return replace(g,next,now).copy(attempts=g.attempts+1,alert=s.engine.handoff)
  }
  fun finish(g:GoalRecord,run:String,text:String,ok:Boolean,now:Long):GoalRecord?{
    val s=g.steps.firstOrNull{it.phase==GoalStepPhase.RUNNING&&it.runId==run}?:return null
    val n=replace(g,s.copy(phase=if(ok)GoalStepPhase.DONE else GoalStepPhase.BLOCKED,
      result=text.take(MAX_RESULT),checkpoint=if(ok)"" else s.checkpoint,runId="",started=0),now)
    return n.copy(paused=!ok,alert=!ok||n.complete||n.attempts>=n.maxAttempts)
  }
  fun stale(g:GoalRecord,now:Long):GoalRecord{
    val s=g.steps.firstOrNull{it.phase==GoalStepPhase.RUNNING&&now-it.started>=STALE}?:return g
    return checkNotNull(finish(g,s.runId,"Lượt trước chưa rõ kết quả; không tự chạy lại. Kiểm tra trước khi tiếp tục.",false,now))
  }
  fun pause(g:GoalRecord,now:Long):GoalRecord{
    val s=g.steps.firstOrNull{it.phase==GoalStepPhase.RUNNING}
    return (if(s==null)g else checkNotNull(finish(g,s.runId,"Đã dừng. Lời gọi đang gửi có thể vẫn tính phí.",false,now))).copy(paused=true,updated=now,alert=false)
  }
  fun resume(g:GoalRecord,now:Long):GoalRecord?{
    if(!g.paused||g.complete||g.attempts>=g.maxAttempts||g.steps.any{it.phase==GoalStepPhase.WAITING})return null
    return g.copy(paused=false,alert=false,updated=now,steps=g.steps.map{if(it.phase==GoalStepPhase.BLOCKED)it.copy(phase=GoalStepPhase.PENDING,result="")else it})
  }
  fun supply(g:GoalRecord,step:String,data:String,now:Long):GoalRecord?{
    val s=g.steps.firstOrNull{it.id==step&&(it.phase==GoalStepPhase.WAITING||it.phase==GoalStepPhase.BLOCKED&&it.engine!=GoalEngine.REVIEW)}?:return null
    require(data.isNotBlank()&&data.length<=MAX_RESULT)
    val n=replace(g,s.copy(phase=GoalStepPhase.DONE,checkpoint="",result="Dữ liệu người dùng duyệt thay cho bước công cụ, chưa xác minh độc lập:\n"+data.take(MAX_RESULT-100)),now)
    return n.copy(paused=false,alert=n.complete||n.attempts>=n.maxAttempts)
  }
  fun context(g:GoalRecord,s:GoalStep):String{
    val deps=g.steps.filter{it.id in s.dependencies&&it.phase==GoalStepPhase.DONE}
    val per=(26_000/deps.size.coerceAtLeast(1)).coerceAtMost(MAX_RESULT)
    val parts=deps.map{
      val extra=if(it.result.length>per)"\n[Kết quả rút gọn]" else ""
      it.id+" · "+it.engine.label+":\n"+it.result.take(per)+extra
    }
    return parts.joinToString("\n\n")
  }
  fun encode(g:GoalRecord):String{
    validate(g)
    return JSONObject().put("v",1).put("id",g.id).put("objective",g.objective).put("binding",g.binding).put("model",g.model)
      .put("web",g.web).put("max",g.maxAttempts).put("attempts",g.attempts).put("paused",g.paused).put("alert",g.alert).put("updated",g.updated)
      .put("adaptive",g.adaptive).put("revisions",JSONArray(g.revisions.map(GoalAdaptive::encodeRevision)))
      .put("steps",JSONArray(g.steps.map{s->JSONObject().put("id",s.id).put("engine",s.engine.name).put("instruction",s.instruction)
        .put("dependencies",JSONArray(s.dependencies)).put("arg",s.arg).put("phase",s.phase.name).put("result",s.result)
        .put("checkpoint",s.checkpoint).put("run",s.runId).put("started",s.started)})).toString()
      .also{require(it.toByteArray(Charsets.UTF_8).size<=1_400_000)}
  }
  fun decode(raw:String):GoalRecord{
    require(raw.length<=1_400_000)
    val o=JSONObject(raw);require(o.getInt("v")==1)
    val a=o.getJSONArray("steps");require(a.length() in 2..MAX_STEPS)
    val steps=List(a.length()){i->val s=a.getJSONObject(i);val d=s.getJSONArray("dependencies");require(d.length()<=MAX_STEPS)
      GoalStep(s.getString("id"),GoalEngine.valueOf(s.getString("engine")),s.getString("instruction"),List(d.length()){d.getString(it)},
        s.getString("arg"),GoalStepPhase.valueOf(s.getString("phase")),s.getString("result"),s.getString("checkpoint"),s.getString("run"),s.getLong("started"))}
    val events=o.optJSONArray("revisions")?:JSONArray()
    require(events.length()<=GoalAdaptive.MAX_REVISIONS)
    val revisions=List(events.length()){GoalAdaptive.decodeRevision(events.getJSONObject(it))}
    return GoalRecord(o.getString("id"),o.getString("objective"),o.getString("binding"),o.getString("model"),o.getBoolean("web"),
      o.getInt("max"),steps,o.getInt("attempts"),o.getBoolean("paused"),o.getBoolean("alert"),o.getLong("updated"),o.optBoolean("adaptive",false),revisions).also(::validate)
  }
}
