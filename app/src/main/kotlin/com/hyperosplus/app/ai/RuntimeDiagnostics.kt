package com.hyperosplus.app.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Local bounded measurements; no prompts, identifiers, endpoints, secrets or response bodies. */
internal data class RuntimeSample(val route:String,val model:String,val status:String,val elapsedMs:Long,
  val firstTextMs:Long?,val calls:Int,val reported:Int,val tokens:Long)
internal object RuntimeDiagnostics{
  private val lock=Any()
  private const val LIMIT=100
  private fun prefs(ctx:Context)=ctx.applicationContext.getSharedPreferences("mimi_runtime_metrics_v1",Context.MODE_PRIVATE)
  fun enabled(ctx:Context)=prefs(ctx).getBoolean("enabled",true)
  fun setEnabled(ctx:Context,value:Boolean)=synchronized(lock){check(prefs(ctx).edit().putBoolean("enabled",value).commit())}
  fun clear(ctx:Context)=synchronized(lock){check(prefs(ctx).edit().remove("samples").commit())}
  fun decode(raw:String):List<RuntimeSample>{
    val a=JSONArray(raw);require(a.length()<=LIMIT)
    return List(a.length()){i->val o=a.getJSONObject(i)
      RuntimeSample(o.getString("route"),o.getString("model"),o.getString("status"),o.getLong("elapsed"),
        if(o.isNull("first"))null else o.getLong("first"),o.getInt("calls"),o.getInt("reported"),o.getLong("tokens"))
        .also{require(it.route in AgentRoute.entries.map{r->r.name}&&AiPolicy.validModel(it.model)&&it.status in setOf("OK","FAILED","STOPPED")&&
          it.elapsedMs>=0&&(it.firstTextMs==null||it.firstTextMs in 0..it.elapsedMs)&&it.calls>=0&&it.reported in 0..it.calls&&it.tokens>=0)}
    }
  }
  fun encode(samples:List<RuntimeSample>)=JSONArray(samples.takeLast(LIMIT).map{s->
    JSONObject().put("route",s.route).put("model",s.model).put("status",s.status).put("elapsed",s.elapsedMs)
      .put("first",s.firstTextMs?:JSONObject.NULL).put("calls",s.calls).put("reported",s.reported).put("tokens",s.tokens)
  }).toString()
  fun list(ctx:Context)=synchronized(lock){decode(prefs(ctx).getString("samples","[]").orEmpty())}
  fun record(ctx:Context,sample:RuntimeSample):Unit=synchronized(lock){
    if(enabled(ctx))check(prefs(ctx).edit().putString("samples",encode(list(ctx)+sample)).commit())
    Unit
  }
}
