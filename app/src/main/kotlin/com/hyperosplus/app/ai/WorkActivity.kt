package com.hyperosplus.app.ai

import org.json.JSONArray
import org.json.JSONObject

internal data class WorkEvent(val at:Long,val label:String)
internal object WorkActivity{
  const val LIMIT=40
  fun add(events:List<WorkEvent>,label:String,now:Long):List<WorkEvent>{
    val clean=label.trim().take(240)
    if(clean.isBlank()||events.lastOrNull()?.label==clean)return events
    val updated=events+WorkEvent(now,clean)
    return if(updated.size<=LIMIT)updated else listOf(updated.first())+updated.takeLast(LIMIT-1)
  }
  fun encode(events:List<WorkEvent>)=JSONArray(events.takeLast(LIMIT).map{JSONObject().put("at",it.at).put("label",it.label)}).toString()
  fun decode(raw:String):List<WorkEvent>{
    if(raw.isBlank())return emptyList()
    return runCatching{
      val a=JSONArray(raw)
      List(minOf(a.length(),LIMIT)){i->
        val o=a.getJSONObject(i)
        WorkEvent(o.getLong("at"),o.getString("label").take(240))
      }
    }.getOrDefault(emptyList())
  }
}
