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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancelAndJoin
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
  suspend fun run(config:AiConfig,capture:VoiceCapture,onText:(String)->Unit,onReady:()->Unit,workspace:String=""):String=MimiVoiceEngine.exclusive{
    coroutineScope{
    val url=MimiVoiceEngine.endpoint(config,workspace,MODEL)
    val pcm=Channel<ByteArray>(192)
    val producer=launch(Dispatchers.IO){
      try{capture.stream(120){buffer,n->
        if(!pcm.trySend(buffer.copyOf(n)).isSuccess)throw AiFailure("Kết nối quá chậm. Đã dừng mic, giữ chữ đã nhận.")
      }}finally{pcm.close()}
    }
    val ready=CompletableDeferred<Unit>()
    val finished=CompletableDeferred<Unit>()
    val accumulator=MimiDictationText()
    val request=Request.Builder().url(url).header("Authorization","Bearer "+config.key).build()
    val socket=MimiVoiceEngine.client.newWebSocket(request,object:WebSocketListener(){
      override fun onOpen(ws:WebSocket,response:Response){
        val session=JSONObject().put("modalities",JSONArray().put("text"))
          .put("input_audio_format","pcm").put("sample_rate",16000)
          .put("input_audio_transcription",JSONObject().put("model","qwen3-asr-flash-realtime").put("language","vi"))
          .put("translation",JSONObject().put("language","vi"))
        if(!ws.send(MimiVoiceEngine.event("session.update").put("session",session).toString())){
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
        response?.code?.let(MimiVoiceEngine::status)
        val error=AiFailure("Kết nối Qwen realtime thất bại.");ready.completeExceptionally(error);finished.completeExceptionally(error);capture.finish()
      }
      override fun onClosed(ws:WebSocket,code:Int,reason:String){
        if(code==1007&&reason.contains("rate limit",true))MimiVoiceEngine.status(429)
        val error=AiFailure("Kết nối realtime kết thúc trước khi nhận đủ chữ.");ready.completeExceptionally(error);finished.completeExceptionally(error);capture.finish()
      }
    })
    try{
      withTimeout(12_000){ready.await()}
      onReady()
      for(chunk in pcm){
        if(socket.queueSize()>512_000)throw AiFailure("Kết nối yếu, đã dừng ghi âm.")
        val audio=Base64.encodeToString(chunk,Base64.NO_WRAP)
        if(!socket.send(MimiVoiceEngine.event("input_audio_buffer.append").put("audio",audio).toString()))throw AiFailure("Không gửi được âm thanh.")
      }
      producer.join()
      if(!socket.send(MimiVoiceEngine.event("session.finish").toString()))throw AiFailure("Không kết thúc được phiên nhận dạng.")
      withTimeout(6_000){finished.await()}
      socket.close(1000,"finished")
      accumulator.snapshot()
    }finally{capture.cancel();socket.cancel();pcm.cancel();producer.cancel()}
    }
  }
}
