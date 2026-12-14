package com.hyperosplus.app.ai

import java.util.UUID

/** Stable physical owners preserve existing checkpoint and artifact references. */
internal object ContinuousTimeline{
  const val MAIN="mimi-main"
  const val PAGE=40
  private const val PREFIX="mimi_run_"
  private const val EVENT="mimi_evt_"
  private val lastAccepted=java.util.concurrent.atomic.AtomicLong(0)
  fun owner(now:Long=System.currentTimeMillis()):String{
    val at=lastAccepted.updateAndGet{previous->maxOf(now,previous+1)}
    return PREFIX+at+"_"+UUID.randomUUID().toString()
  }
  fun isWork(owner:String)=owner.startsWith(PREFIX)
  fun isEvent(owner:String)=owner.startsWith(EVENT)
  fun eventOwner(eventId:String,at:Long)=EVENT+at+"_"+ProactivePolicy.hash(eventId).take(32)
  fun time(owner:String,fallback:Long):Long{
    val prefix=when{isWork(owner)->PREFIX;isEvent(owner)->EVENT;else->return fallback}
    return owner.removePrefix(prefix).substringBefore('_').toLongOrNull()?:fallback
  }
  fun main()=AgentWebConversation(id=MAIN,title="Mimi",titleLocked=true)
  fun matches(row:TimelineRow,query:String)=query.isBlank()||row.user.contains(query,true)||row.answer.contains(query,true)
  fun merge(vararg groups:List<TimelineRow>):List<TimelineRow>{
    val items=linkedMapOf<String,TimelineRow>()
    for(group in groups)for(row in group)items[row.key]=row
    return items.values.sortedWith(compareBy<TimelineRow>{it.at}.thenBy{it.owner}.thenBy{it.position})
  }
  fun contextual(rows:List<TimelineRow>,query:String,parent:String?=null):List<ChatTurn>{
    val safe=rows.filter{it.complete&&it.answer.isNotBlank()&&!it.user.startsWith("[Đính kèm]")&&SessionRecall.searchable(it.turn())}
    val keys=SessionRecall.terms(query)
    val recent=safe.takeLast(if(parent==null)12 else 3)
    val related=safe.filter{row->
      val words=SessionRecall.terms(row.user)
      words.intersect(keys).size>=minOf(2,keys.size).coerceAtLeast(1)||row.owner==parent
    }.takeLast(32)
    val parentTurns=safe.filter{it.owner==parent}.takeLast(6)
    val selected=merge(related,recent).filter{it.owner!=parent}
    return (selected+parentTurns).map{it.turn()}
  }
  private val continuation=Regex("\\b(nho|bo sung|them|sua lai|cap nhat|tiep tuc|tra cuu lai|kiem tra lai)\\b|^(con|vay|the|search web|sao ko search|sao khong search)\\b")
  private val fragment=Regex("^(?:di |ve |ngay |thu |hai nguoi|mot nguoi|\\d+ nguoi|uu tien |ngan sach |chi phi |khong can |dung )")
  private val travel=Regex("\\b(ve may bay|chuyen bay|du lich|khach san|vietjet|vietnam airlines|ha noi)\\b")
  private val namedWork=Regex("^(?:u\\d{1,5}|[a-z][a-z0-9_-]*\\d[a-z0-9_-]*)$")
  fun parent(query:String,active:List<Pair<String,String>>,explicit:String?=null):String?{
    explicit?.let{return it}
    val normalized=SessionRecall.normalize(query).trim()
    val keys=SessionRecall.terms(query)
    if(active.size==1&&fragment.containsMatchIn(normalized)&&query.length<=100){
      val candidate=active.single()
      val created=time(candidate.first,0)
      if(created>0&&System.currentTimeMillis()-created in 0L..60_000L&&travel.containsMatchIn(SessionRecall.normalize(candidate.second)))return candidate.first
    }
    if(!continuation.containsMatchIn(normalized)&&!ContextualWeb.dependent(query))return null
    val ranked=active.map{(owner,text)->
      val overlap=SessionRecall.terms(text).intersect(keys)
      val score=overlap.size+overlap.count{namedWork.matches(it)}*3
      owner to score
    }.sortedByDescending{it.second}
    val first=ranked.firstOrNull()?:return null
    if(first.second>=2&&first.second>(ranked.getOrNull(1)?.second?:0))return first.first
    if(active.size==1&&ContextualWeb.bareSearch(query))return first.first
    return null
  }
}
internal data class TimelineRow(val owner:String,val position:Int,val user:String,val answer:String,
  val webQuery:String="",val at:Long=0,val complete:Boolean=true){
  val key get()=owner+":"+position
  fun turn()=ChatTurn(user,answer,webQuery)
}
