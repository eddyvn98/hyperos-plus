package com.hyperosplus.app.ai

import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Semaphore
import okhttp3.OkHttpClient
import org.json.JSONObject

/** Shared, explicitly configured Singapore voice transport. A voice session never waits behind chat jobs. */
internal object MimiVoiceEngine{
  private val workspace=Regex("[a-z0-9-]{1,80}\\.ap-southeast-1\\.maas\\.aliyuncs\\.com")
  private val slot=Semaphore(1)
  private val cooldown=java.util.concurrent.atomic.AtomicLong(0L)
  val client=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .connectTimeout(10,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).pingInterval(20,TimeUnit.SECONDS).build()
  fun host(value:String):String?=try{
    val raw=value.trim()
    val uri=URI(if(raw.contains("://"))raw else "wss://"+raw)
    val h=uri.host.orEmpty()
    if(uri.scheme !in setOf("wss","https")||uri.userInfo!=null||uri.port!=-1||uri.rawQuery!=null||uri.rawFragment!=null||
      uri.rawPath.trimEnd('/') !in setOf("","/api-ws/v1/realtime","/compatible-mode/v1")||!workspace.matches(h))null else h
  }catch(_:Exception){null}
  const val SHARED_HOST="dashscope-intl.aliyuncs.com"
  fun resolveHost(chatEndpoint:String,workspaceOverride:String=""):String? =
    host(chatEndpoint)?:host(workspaceOverride)?:if(AiPolicy.endpoint(chatEndpoint)!=null&&URI(chatEndpoint.trim()).host==SHARED_HOST)SHARED_HOST else null
  fun callModel(chatEndpoint:String,workspaceOverride:String=""):String{
    val resolved=resolveHost(chatEndpoint,workspaceOverride)?:throw AiFailure("Endpoint DashScope không hợp lệ.")
    return if(resolved==SHARED_HOST)"qwen3.5-omni-flash-realtime" else "qwen3.8-omni-flash-realtime"
  }
  fun workspaceInput(value:String):String?{
    val input=value.trim()
    return host(input)?:if(Regex("[a-z0-9-]{1,80}").matches(input))host(input+".ap-southeast-1.maas.aliyuncs.com")else null
  }
  fun endpoint(config:AiConfig,workspaceOverride:String,model:String):String{
    val h=resolveHost(config.endpoint,workspaceOverride)?:throw AiFailure("Endpoint DashScope không hợp lệ.")
    require(AiPolicy.validModel(model))
    if(h==SHARED_HOST&&model=="qwen3.8-omni-flash-realtime")throw AiFailure("Omni 3.8 cần workspace riêng.")
    return "wss://"+h+"/api-ws/v1/realtime?model="+model
  }
  fun event(type:String)=JSONObject().put("event_id","event_"+java.util.UUID.randomUUID()).put("type",type)
  suspend fun <T> exclusive(block:suspend()->T):T{
    if(cooldown.get()>android.os.SystemClock.elapsedRealtime())throw AiFailure("Realtime đang bị giới hạn API. Thử lại sau.")
    if(!slot.tryAcquire())throw AiFailure("Đang có phiên giọng nói.")
    try{return block()}finally{slot.release()}
  }
  fun status(code:Int){
    ProviderGate.httpStatus(code)
    if(code==429)cooldown.set(android.os.SystemClock.elapsedRealtime()+30_000)
  }
}
