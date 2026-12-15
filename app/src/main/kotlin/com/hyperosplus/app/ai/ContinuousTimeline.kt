package com.hyperosplus.app.ai

import java.util.UUID

/** Stable physical owners preserve existing checkpoint and artifact references. */
internal object ContinuousTimeline{
  const val MAIN="mimi-main"
  const val PAGE=40
  private const val PREFIX="mimi_run_"
  private const val EVENT="mimi_evt_"
  private const val CALL="mimi_call_"
  private val lastAccepted=java.util.concurrent.atomic.AtomicLong(0)
  fun owner(now:Long=System.currentTimeMillis()):String{
    val at=lastAccepted.updateAndGet{previous->maxOf(now,previous+1)}
    return PREFIX+at+"_"+UUID.randomUUID().toString()
  }
  fun callOwner(now:Long=System.currentTimeMillis()):String{
    val at=lastAccepted.updateAndGet{previous->maxOf(now,previous+1)}
    return CALL+at+"_"+UUID.randomUUID().toString()
  }
  fun isWork(owner:String)=owner.startsWith(PREFIX)
  fun isEvent(owner:String)=owner.startsWith(EVENT)
  fun isCall(owner:String)=owner.startsWith(CALL)
  fun eventOwner(eventId:String,at:Long)=EVENT+at+"_"+ProactivePolicy.hash(eventId).take(32)
  fun time(owner:String,fallback:Long):Long{
    val prefix=when{isWork(owner)->PREFIX;isEvent(owner)->EVENT;isCall(owner)->CALL;else->return fallback}
    return owner.removePrefix(prefix).substringBefore('_').toLongOrNull()?:fallback
  }
  fun main()=AgentWebConversation(id=MAIN,title="Mimi",titleLocked=true)
  fun matches(row:TimelineRow,query:String)=query.isBlank()||row.user.contains(query,true)||row.answer.contains(query,true)
  fun merge(vararg groups:List<TimelineRow>):List<TimelineRow>{
    val items=linkedMapOf<String,TimelineRow>()
    for(group in groups)for(row in group){
      val old=items[row.key]
      if(old==null||!old.complete||row.complete){
        items[row.key]=if(old?.complete==true&&row.complete)row.copy(answeredAt=maxOf(old.answeredAt,row.answeredAt))else row
      }
    }
    return items.values.sortedWith(compareBy<TimelineRow>{it.at}.thenBy{it.owner}.thenBy{it.position})
  }
  fun messages(rows:List<TimelineRow>):List<TimelineMessage>{
    val result=mutableListOf<TimelineMessage>()
    for(row in rows){
      if(!isEvent(row.owner))result.add(TimelineMessage(row,false,row.at))
      result.add(TimelineMessage(row,true,maxOf(row.at,row.answeredAt)))
    }
    return mergeMessages(result)
  }
  fun mergeMessages(vararg groups:List<TimelineMessage>):List<TimelineMessage>{
    val items=linkedMapOf<String,TimelineMessage>()
    for(group in groups)for(message in group){
      val old=items[message.key]
      if(old==null||!old.row.complete||message.row.complete){
        items[message.key]=if(old?.row?.complete==true&&message.row.complete&&message.assistant)
          message.copy(at=maxOf(old.at,message.at)) else message
      }
    }
    // The other half of a turn may already be loaded on a separate page.
    val completed=items.values.filter{it.row.complete}.associateBy{it.row.key}
    val ordered=items.values.map{msg->
      val done=completed[msg.row.key]
      if(!msg.assistant&&done!=null)msg.copy(row=done.row) else msg
    }.sortedWith(compareBy<TimelineMessage>{it.at}.thenBy{it.row.owner}.thenBy{it.row.position}.thenBy{it.assistant})
    return ordered.mapIndexed{i,message->
      val prior=ordered.getOrNull(i-1)
      message.copy(showReference=message.assistant&&!isEvent(message.row.owner)&&(prior==null||prior.assistant||prior.row.key!=message.row.key))
    }
  }
  const val FAILED_NOTICE_MS=45_000L
  fun unexecutedDeviceReply(row:TimelineRow):Boolean=
    row.complete && row.answer.isNotBlank() &&
      PhoneReplyPresentation.visible(row.user,row.answer).trim().let{
        it==PhoneReplyPresentation.NOT_EXECUTED||it==PhoneReplyPresentation.STOPPED||
          it.startsWith(PhoneReplyPresentation.STOPPED+"\n\n**Kết quả thiết bị thực tế:**")
      }

  /** Archive presentation only; original rows and checkpoints remain in storage and search. */
  fun chatMessages(messages:List<TimelineMessage>,running:Set<String>,unsaved:Set<String>,
    archiveInactive:Boolean=false,nowMs:Long=System.currentTimeMillis()):List<TimelineMessage>{
    val merged=mergeMessages(messages)
    return mergeMessages(merged.filter{m->
      val row=m.row
      val work=isWork(row.owner)||row.owner==MAIN
      val busy=row.owner in running||row.owner in unsaved
      val endedWithoutUsefulReply=work&&!busy&&(!row.complete||
        unexecutedDeviceReply(row)&&nowMs-maxOf(row.at,row.answeredAt)>=FAILED_NOTICE_MS)
      !(archiveInactive&&endedWithoutUsefulReply) &&
        (!m.assistant||row.complete||row.answer.isNotBlank()||busy)
    })
  }

  fun contextual(rows:List<TimelineRow>,query:String,parent:String?=null,linkedOwners:Set<String> = emptySet(),budgetBytes:Int=600_000):List<ChatTurn>{
    val safe=rows.filter{it.complete&&it.answer.isNotBlank()&&!it.user.startsWith("[Đính kèm]")&&SessionRecall.searchable(it.turn())}
      .sortedWith(compareBy<TimelineRow>{maxOf(it.at,it.answeredAt)}.thenBy{it.owner}.thenBy{it.position})
    val keys=SessionRecall.terms(query)
    val budget=budgetBytes.coerceIn(48_000,1_200_000).toLong()
    val selected=linkedMapOf<String,TimelineRow>()
    var used=0L
    fun add(row:TimelineRow,ceiling:Long){
      if(row.key in selected)return
      val cost=SessionContext.estimate(row.turn())*3
      if(used+cost>ceiling&&selected.isNotEmpty())return
      selected[row.key]=row;used+=cost
    }
    // Explicit parent and ancestors take precedence. Keep a separate relevance budget.
    safe.asReversed().filter{it.owner==parent}.forEach{add(it,budget/3)}
    safe.asReversed().filter{it.owner in linkedOwners&&it.owner!=parent}.forEach{add(it,budget/2)}
    val related=safe.map{row->
      val user=SessionRecall.terms(row.user).intersect(keys).size
      val answer=SessionRecall.terms(row.answer).intersect(keys).size
      row to (user*3+answer)
    }.filter{it.second>0}.sortedWith(compareByDescending<Pair<TimelineRow,Int>>{it.second}.thenByDescending{maxOf(it.first.at,it.first.answeredAt)})
    related.forEach{add(it.first,budget*2/3)}
    safe.asReversed().forEach{add(it,budget)}
    return (safe.filter{it.key in selected&&it.owner!=parent}+safe.filter{it.key in selected&&it.owner==parent}).map{it.turn()}
  }
  private val continuation=Regex("\\b(nho|bo sung|them|sua lai|cap nhat|tiep tuc|tra cuu lai|kiem tra lai)\\b|^(con|vay|the|search web|sao ko search|sao khong search)\\b")
  private val fragment=Regex("^(?:di |ve |ngay |thu |hai nguoi|mot nguoi|\\d+ nguoi|uu tien |ngan sach |chi phi |khong can |dung )")
  private val travel=Regex("\\b(ve may bay|chuyen bay|du lich|khach san|vietjet|vietnam airlines|ha noi)\\b")
  private val namedWork=Regex("^(?:u\\d{1,5}|[a-z][a-z0-9_-]*\\d[a-z0-9_-]*)$")
  private val modifier=Regex("\\b(nho|bo sung|them|sua lai|cap nhat|uu tien|giu nguyen|khong can|dung)\\b")
  fun isSteering(query:String):Boolean{
    val q=SessionRecall.normalize(query).trim()
    return query.length<=1500&&!q.endsWith("?")&&modifier.containsMatchIn(q)&&
      !ContextualWeb.explicit(query)&&!Regex("^(hoi|tim|nghien cuu|so sanh|phan tich|kiem tra)\\b").containsMatchIn(q)&&
      com.hyperosplus.app.memory.MemoryPolicy.safe(query)
  }
  fun parent(query:String,active:List<Pair<String,String>>,explicit:String?=null,now:Long=System.currentTimeMillis()):String?{
    explicit?.let{return it}
    val normalized=SessionRecall.normalize(query).trim()
    val keys=SessionRecall.terms(query)
    val travelRuns=active.filter{travel.containsMatchIn(SessionRecall.normalize(it.second))}
    if(travelRuns.size==1&&fragment.containsMatchIn(normalized)&&query.length<=100){
      val candidate=travelRuns.single()
      val created=time(candidate.first,0)
      if(created>0&&now-created in -1000L..60_000L&&travel.containsMatchIn(SessionRecall.normalize(candidate.second)))return candidate.first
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
    if(active.size==1&&isSteering(query)&&normalized.startsWith("nho ")&&keys.intersect(SessionRecall.terms(active.single().second)).isNotEmpty())return first.first
    return null
  }
}
internal data class TimelineRow(val owner:String,val position:Int,val user:String,val answer:String,
  val webQuery:String="",val at:Long=0,val complete:Boolean=true,val answeredAt:Long=at){
  val key get()=owner+":"+position
  fun turn()=ChatTurn(user,answer,webQuery)
}

internal data class TimelineMessage(val row:TimelineRow,val assistant:Boolean,val at:Long,val showReference:Boolean=false){
  val ref get()=MimiMessageRef(row.owner,row.position,assistant)
  val key get()=ref.key
}

/** Role and turn position are part of the stable reply address. */
internal data class MimiMessageRef(val owner:String,val position:Int,val assistant:Boolean){
  val key get()=owner+":"+position+(if(assistant)":reply" else ":user")
}
internal data class MimiMessageQuote(val ref:MimiMessageRef,val text:String){
  val preview get()=text.replace(Regex("\\s+")," ").trim().take(160)
}
