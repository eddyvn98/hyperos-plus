package com.hyperosplus.app.ai

import kotlinx.coroutines.currentCoroutineContext
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Scoped accounting. Only counts and timings, never prompts, credentials or payloads. */
internal class GraphMeter private constructor(initial:Snapshot):AbstractCoroutineContextElement(Key){
  internal data class Snapshot(val calls:Int=0,val reported:Int=0,val tokens:Long=0,val elapsedMs:Long=0){
    fun json()=JSONObject().put("calls",calls).put("reported",reported).put("tokens",tokens).put("elapsedMs",elapsedMs)
    fun label():String="$calls lượt API · "+(if(reported==0)"chưa có token báo cáo" else "$tokens token đã báo cáo")+
      (if(calls>reported)" · "+(calls-reported)+" lượt chưa có usage" else "")+" · "+(elapsedMs/1000)+"s xử lý"
  }
  private var calls=initial.calls
  private var reported=initial.reported
  private var tokens=initial.tokens
  private val baseElapsed=initial.elapsedMs
  private val start=System.nanoTime()
  @Synchronized fun snapshot()=Snapshot(calls,reported,tokens,baseElapsed+(System.nanoTime()-start).coerceAtLeast(0)/1_000_000)
  @Synchronized private fun begin():Ticket{calls++;return Ticket(this)}
  @Synchronized private fun add(value:Int?){if(value!=null&&value>=0){reported++;tokens+=value.toLong()}}
  internal class Ticket(private val meter:GraphMeter){
    private val closed=AtomicBoolean(false)
    fun finish(tokens:Int?){if(closed.compareAndSet(false,true))meter.add(tokens)}
  }
  fun checkpoint(raw:String)=JSONObject(raw).put("meter",snapshot().json()).toString()
  companion object Key:CoroutineContext.Key<GraphMeter>{
    fun restore(raw:String):GraphMeter{
      val state=if(raw.isBlank())Snapshot() else {
        val m=JSONObject(raw).optJSONObject("meter")
        if(m==null)Snapshot() else Snapshot(m.getInt("calls"),m.getInt("reported"),m.getLong("tokens"),m.getLong("elapsedMs")).also{
          require(it.calls in 0..10000&&it.reported in 0..it.calls&&it.tokens in 0..10_000_000_000L&&it.elapsedMs in 0..31_536_000_000L)
        }
      }
      return GraphMeter(state)
    }
    suspend fun ticket():Ticket?=currentCoroutineContext()[Key]?.begin()
    suspend fun <T> track(usage:(T)->Int?,block:suspend()->T):T{
      val ticket=ticket()
      try{
        val result=block()
        ticket?.finish(usage(result))
        return result
      }finally{ticket?.finish(null)}
    }
  }
}

internal data class GraphTrace(val budget:Int,val spent:Int,val steps:List<String>,val pending:List<String>,val usage:GraphMeter.Snapshot){
  fun markdown():String=buildString{
    append("\n\n---\n**Nhật ký thực thi Mimi** · "+spent+"/"+budget+" đơn vị công cụ")
    if(steps.isNotEmpty())append("\n"+steps.joinToString("\n"){"- "+it})
    append("\n\n"+usage.label()+". Số token là usage nhận được, không phải hóa đơn; lượt bị gián đoạn có thể chưa được thống kê.")
  }
  companion object{
    fun of(state:AgentGraph.State,meter:GraphMeter)=GraphTrace(state.budget,state.observations.sumOf{GraphToolRegistry.cost(it.action.tool)},
      state.observations.map{
        (if(it.ok)"Hoàn tất: " else "Không hoàn tất: ")+(GraphToolRegistry.definition(it.action.tool)?.label?: "Kế hoạch không hợp lệ")+
          (if(it.sources.isNotEmpty())" · "+it.sources.size+" nguồn" else "")
      },
      (listOfNotNull(state.pending)+state.queued).map{GraphToolRegistry.definition(it.tool)?.label?:it.tool},
      meter.snapshot())
  }
}
