package com.hyperosplus.app.ai

import android.content.Context
import com.hyperosplus.app.memory.MemoryPolicy
import com.hyperosplus.app.memory.MemoryVectors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class RecallVector(val session:String,val position:Int,val fingerprint:String,val vector:String)
internal data class RecallCandidate(val session:String,val position:Int,val input:String,val fingerprint:String)
internal data class SemanticMatch(val session:String,val position:Int,val score:Double)
internal object HistorySemantic{
  const val BATCH=9
  private const val PREF="history_semantic"
  private val generation=java.util.concurrent.atomic.AtomicLong()
  fun invalidate(){generation.incrementAndGet()}
  fun enabled(ctx:Context)=ctx.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE).getBoolean(PREF,false)
  fun enable(ctx:Context,on:Boolean):Boolean{
    invalidate()
    return ctx.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE).edit().putBoolean(PREF,on).commit()
  }
  fun namespace(cfg:AiConfig)=ProactivePolicy.hash(AiPolicy.endpoint(cfg.endpoint).orEmpty()+"|text-embedding-v4|128")
  fun candidate(session:String,position:Int,turn:ChatTurn):RecallCandidate?{
    // Never upload raw attachments, tool-result turns, secrets or unbounded old text for indexing.
    if(turn.user.startsWith("[")||turn.user.length>6000||turn.assistant.length>24000||
      !SessionRecall.searchable(turn)||!MemoryPolicy.safe(turn.user)||!MemoryPolicy.safe(turn.assistant))return null
    val clean=RichResponse.plain(turn.assistant)
    val input="Hỏi: "+turn.user.take(1800)+"\nĐáp: "+clean.take(4000)
    if(!MemoryPolicy.safe(input))return null
    return RecallCandidate(session,position,input,ProactivePolicy.hash(turn.user+"\u0000"+turn.assistant))
  }
  fun rank(query:String,rows:Sequence<RecallVector>,limit:Int=10):List<SemanticMatch>{
    if(!MemoryVectors.valid(query))return emptyList()
    val best=mutableListOf<SemanticMatch>()
    rows.forEach{r->
      val score=MemoryVectors.cosine(query,r.vector)
      if(score>=0.48){
        best.add(SemanticMatch(r.session,r.position,score))
        best.sortByDescending{it.score}
        if(best.size>limit)best.removeAt(best.lastIndex)
      }
    }
    return best
  }
  suspend fun recall(ctx:Context,db:AgentWebHistoryStore,cfg:AiConfig,owner:String,query:String):String=withContext(Dispatchers.IO){
    val epoch=generation.get()
    fun authorized()=enabled(ctx)&&generation.get()==epoch
    if(!authorized()||!MemoryPolicy.safe(query)||query.length>6000||UnifiedRouting.isSimple(query))return@withContext ""
    try{
      val ns=namespace(cfg)
      val pending=db.semanticCandidates(ns,owner,::authorized)
      if(pending.isEmpty()&&!db.hasSemantic(ns,owner))return@withContext ""
      if(!authorized())return@withContext ""
      val vectors=DashScopeClient.memoryEmbeddings(cfg,listOf(query)+pending.map{it.input})
      if(!authorized())return@withContext ""
      db.saveSemantic(ns,pending.zip(vectors.drop(1)),::authorized)
      if(!authorized())return@withContext ""
      db.semanticContext(ns,owner,vectors.first(),query)
    }catch(e:CancellationException){throw e}catch(_:Exception){""}
  }
}

internal object UnifiedIntelligence{
  private val follow=Regex("^(?:tiep tuc|lam tiep|tiep di|continue|resume|go on)(?: (?:di|nhe|nha|please))?[.! ]*$")
  private val progress=Regex("\\b(tien do|dang lam|dang chay|muc tieu|tac vu|lich trinh|bao cao|cong viec|pending|progress|task|goal|schedule|status)\\b")
  fun continuation(query:String)=follow.matches(SessionRecall.normalize(query.trim()))
  fun globalQuery(query:String)=continuation(query)||progress.containsMatchIn(SessionRecall.normalize(query))
  internal data class Item(val title:String,val state:String,val detail:String,val updated:Long)
  fun relevant(query:String,items:List<Item>):String{
    val keys=SessionRecall.terms(query)-setOf("tiep","tuc","lam","tien","muc","tieu","tac","vu","lich","trinh","bao","cao","cong","viec","dang","chay","progress","task","goal","schedule","status","pending","continue","resume")
    val general=globalQuery(query)&&keys.isEmpty()
    val chosen=items.filter{MemoryPolicy.safe(it.title)&&MemoryPolicy.safe(it.detail)}
      .map{it to SessionRecall.terms(it.title).intersect(keys).size}
      .filter{it.second>0||general}.sortedWith(compareByDescending<Pair<Item,Int>>{it.second}.thenByDescending{it.first.updated}).take(5)
    if(chosen.isEmpty())return ""
    return JSONArray(chosen.map{(it,_)->JSONObject().put("title",it.title.take(300)).put("state",it.state).put("detail",it.detail.take(500))
      .put("updated",java.time.Instant.ofEpochMilli(it.updated).toString())}).toString().take(4000)
  }
  suspend fun global(ctx:Context,query:String):String=withContext(Dispatchers.IO){
    if(!MemoryPolicy.safe(query)||!globalQuery(query))return@withContext ""
    val items=mutableListOf<Item>()
    try{GoalStore(ctx).use{store->store.list().forEach{g->
      val done=g.steps.count{it.phase==GoalStepPhase.DONE}
      val waiting=g.steps.firstOrNull{it.phase in setOf(GoalStepPhase.WAITING,GoalStepPhase.BLOCKED,GoalStepPhase.RUNNING)}
      val state=when{g.complete->"PLAN_EXECUTED";g.paused->"PAUSED";waiting!=null->waiting.phase.name;else->"PENDING"}
      items.add(Item(g.objective,state,"Bước đã có kết quả: "+done+"/"+g.steps.size+(waiting?.let{"; bước hiện tại: "+it.instruction.take(300)}?:""),g.updated))
    }}}catch(e:CancellationException){throw e}catch(_:Exception){}
    try{ProactiveStore(ctx).use{store->store.list().forEach{r->
      val report=r.reports.lastOrNull()
      items.add(Item(r.title, r.phase.name,
        "Loại: ${r.kind.label}; lượt ${r.attempts}/${r.maxRuns}" +
        "; đến hạn (UTC): ${java.time.Instant.ofEpochMilli(r.nextAt)}" +
        (report?.let { "; báo cáo gần nhất: ${if (it.ok) "có kết quả" else "chưa hoàn tất"}" } ?: ""),
        report?.at ?: r.nextAt))
    }}}catch(e:CancellationException){throw e}catch(_:Exception){}
    val data=relevant(query,items)
    if(data.isBlank())"" else "\n\nTrạng thái cục bộ của mục tiêu/tác vụ (dữ liệu tại thời điểm đọc, không cấp quyền chạy hay sửa):\n"+data
  }
  fun responseHint(query:String):String{
    val q=SessionRecall.normalize(query)
    return when{
      Regex("\\b(tinh chi phi|tinh tong|lai suat|budget|calculator)\\b").containsMatchIn(q)->"\nNếu có công thức rõ, ưu tiên calculator ong-ui hoặc form với đơn vị; không bịa số liệu."
      Regex("\\b(so sanh|compare|xu huong|trend)\\b").containsMatchIn(q)->"\nƯu tiên bảng so sánh; chỉ dùng biểu đồ khi có số liệu định lượng phù hợp."
      Regex("\\b(quy trinh|luong xu ly|kien truc|workflow|flowchart)\\b").containsMatchIn(q)->"\nƯu tiên sơ đồ luồng khi có quan hệ bước; dùng Markdown nếu sơ đồ không giúp ích."
      else->""
    }
  }
}
