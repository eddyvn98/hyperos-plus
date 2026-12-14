package com.hyperosplus.app.ai

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import java.net.URI
import java.util.concurrent.TimeUnit

/** Only source transcription is inserted into the draft, never translated output. */
internal class MimiDictationText{
  private val parts=linkedMapOf<String,String>()
  private val done=hashSetOf<String>()
  @Synchronized fun snapshot():String=parts.values.filter{it.isNotBlank()}.joinToString(" ").take(AiPolicy.MAX_TEXT)
  @Synchronized fun accept(event:JSONObject):String?{
    val id=event.optString("item_id")
    if(id.isBlank())return null
    when(event.optString("type")){
      "conversation.item.input_audio_transcription.text"->{
        if(id in done)return null
        parts[id]=event.optString("text")+event.optString("stash")
      }
      "conversation.item.input_audio_transcription.completed"->{
        parts[id]=event.optString("transcript",parts[id].orEmpty());done.add(id)
      }
      else->return null
    }
    return snapshot()
  }
}
internal object MimiRealtimeDictation{
  const val MODEL="qwen3.5-livetranslate-flash-realtime"
  private val client=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .connectTimeout(10,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).pingInterval(20,TimeUnit.SECONDS).build()
  fun endpoint(config:AiConfig):String{
    val allowed=AiPolicy.endpoint(config.endpoint)?:throw AiFailure("Endpoint không hợp lệ.")
    val host=URI(allowed).host
    return "wss://"+host+"/api-ws/v1/realtime?model="+MODEL
  }
  private fun event(type:String)=JSONObject().put("event_id","event_"+java.util.UUID.randomUUID()).put("type",type)
  suspend fun run(config:AiConfig,capture:VoiceCapture,onText:(String)->Unit,onReady:()->Unit):String{
    val ready=CompletableDeferred<Unit>()
    val finished=CompletableDeferred<Unit>()
    val accumulator=MimiDictationText()
    val request=Request.Builder().url(endpoint(config)).header("Authorization","Bearer "+config.key).build()
    val socket=client.newWebSocket(request,object:WebSocketListener(){
      override fun onOpen(ws:WebSocket,response:Response){
        val session=JSONObject().put("modalities",JSONArray().put("text"))
          .put("input_audio_format","pcm").put("sample_rate",16000)
          .put("input_audio_transcription",JSONObject().put("model","qwen3-asr-flash-realtime").put("language","vi"))
          .put("translation",JSONObject().put("language","vi"))
        if(!ws.send(event("session.update").put("session",session).toString())){
          val error=AiFailure("Không cấu hình được nhận dạng realtime.");ready.completeExceptionally(error);finished.completeExceptionally(error);capture.finish()
        }
      }
      override fun onMessage(ws:WebSocket,text:String){
        try{
          val event=JSONObject(text)
          when(event.optString("type")){
            "session.updated"->ready.complete(Unit)
            "session.finished"->finished.complete(Unit)
            "error","conversation.item.input_audio_transcription.failed"->{
              val error=AiFailure("Qwen realtime báo lỗi. Kiểm tra quyền model và endpoint.")
              ready.completeExceptionally(error);finished.completeExceptionally(error);capture.finish()
            }
            else->accumulator.accept(event)?.let(onText)
          }
        }catch(_:Exception){val error=AiFailure("Không đọc được kết quả nhận dạng.");ready.completeExceptionally(error);finished.completeExceptionally(error);capture.finish()}
      }
      override fun onFailure(ws:WebSocket,t:Throwable,response:Response?){
        val error=AiFailure("Kết nối Qwen realtime thất bại.");ready.completeExceptionally(error);finished.completeExceptionally(error);capture.finish()
      }
      override fun onClosed(ws:WebSocket,code:Int,reason:String){
        val error=AiFailure("Kết nối realtime kết thúc trước khi nhận đủ chữ.");ready.completeExceptionally(error);finished.completeExceptionally(error);capture.finish()
      }
    })
    try{
      withTimeout(12_000){ready.await()}
      onReady()
      runInterruptible(Dispatchers.IO){
        capture.record(onPcm={buffer,n->
          if(socket.queueSize()>512_000)throw AiFailure("Kết nối yếu, đã dừng ghi âm.")
          val audio=Base64.encodeToString(buffer,0,n,Base64.NO_WRAP)
          if(!socket.send(event("input_audio_buffer.append").put("audio",audio).toString()))throw AiFailure("Không gửi được âm thanh.")
        },maxSeconds=120)
      }
      if(!socket.send(event("session.finish").toString()))throw AiFailure("Không kết thúc được phiên nhận dạng.")
      withTimeout(6_000){finished.await()}
      socket.close(1000,"finished")
      return accumulator.snapshot()
    }finally{capture.cancel();socket.cancel()}
  }
}
