package com.hyperosplus.app.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

internal class MimiCallControl{
  val capture=VoiceCapture()
  val muted=AtomicBoolean(false)
  val speaker=AtomicBoolean(true)
  fun stop(){capture.cancel()}
}

/** Nonblocking writes and generation tokens prevent queued stale speech after interruption. */
internal class MimiCallPlayback:AutoCloseable{
  private val track=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
    .setAudioFormat(AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
      .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
    .setBufferSizeInBytes(maxOf(4800,AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT)*2))
    .setTransferMode(AudioTrack.MODE_STREAM).build()
  private var generation=0L
  private var closed=false
  init{if(track.state!=AudioTrack.STATE_INITIALIZED){track.release();throw AiFailure("Không khởi tạo được loa.")}}
  @Synchronized fun generation()=generation
  @Synchronized fun interrupt(){
    generation++
    if(!closed){runCatching{track.pause()};runCatching{track.flush()}}
  }
  @Synchronized fun write(epoch:Long,bytes:ByteArray,offset:Int):Int{
    if(closed||epoch!=generation)return -1
    if(track.playState!=AudioTrack.PLAYSTATE_PLAYING)track.play()
    val written=track.write(bytes,offset,bytes.size-offset,AudioTrack.WRITE_NON_BLOCKING)
    if(written<0)throw AiFailure("Không phát được âm thanh cuộc gọi ("+written+").")
    return written
  }
  @Synchronized override fun close(){if(!closed){interrupt();closed=true;track.release()}}
}
internal data class MimiCallTurn(val owner:String,val user:String,val assistant:String)
internal object MimiLiveCall{
  const val MODEL="qwen3.8-omni-flash-realtime"
  fun session(instructions:String,model:String=MODEL):JSONObject{
    val modern=model==MODEL
    val vad=if(modern) "semantic_vad_ec" else "server_vad"
    val detection=JSONObject().put("type",vad)
    if(!modern)detection.put("threshold",0.35).put("silence_duration_ms",700)
    val session=JSONObject().put("modalities",JSONArray().put("text").put("audio"))
      .put("voice","Tina")
      .put("input_audio_transcription",JSONObject().put("model","qwen3-asr-flash-realtime"))
      .put("instructions",(instructions.take(22000)+"\nKhi cuộc gọi vừa kết nối và chưa có lời người dùng, chủ động chào một câu ngắn bằng tiếng Việt, như: Mimi đây, bạn muốn nói chuyện gì? Sau đó đối thoại tự nhiên, phản hồi mỗi lượt nói, không đọc định dạng Markdown.").take(24000))
      .put("turn_detection",detection)
    if(modern){
      session.put("audio",JSONObject().put("input",JSONObject().put("format",JSONObject().put("type","pcm").put("sample_rate",16000)))
        .put("output",JSONObject().put("format",JSONObject().put("type","pcm").put("sample_rate",24000))))
    }else{
      // Omni 3.5's documented legacy PCM fields fix input to 16 kHz and output to 24 kHz.
      session.put("input_audio_format","pcm").put("output_audio_format","pcm")
    }
    return session
  }
  fun greetingEvent()=MimiVoiceEngine.event("response.create")
  fun providerError(event:JSONObject):String{
    val error=event.optJSONObject("error")
    val code=error?.optString("code").orEmpty().takeIf{it.matches(Regex("[A-Za-z0-9_.-]{1,80}"))}.orEmpty()
    val param=error?.optString("param").orEmpty().takeIf{it.matches(Regex("[A-Za-z0-9_.-]{1,80}"))}.orEmpty()
    val codeLabel=if(code.isNotEmpty()) " ("+code+")" else ""
    val paramLabel=if(param.isNotEmpty()) " · "+param else ""
    return "Omni từ chối yêu cầu"+codeLabel+paramLabel+". Kiểm tra model và quyền API key."
  }
  fun responseText(response:JSONObject):String{
    val out=response.optJSONArray("output")?:return ""
    val text=mutableListOf<String>()
    for(i in 0 until out.length()){
      val item=out.optJSONObject(i)?:continue
      if(item.optString("type")!="message")continue
      val content=item.optJSONArray("content")?:continue
      for(j in 0 until content.length()){
        val part=content.optJSONObject(j)?:continue
        val value=part.optString("transcript").ifBlank{part.optString("text")}
        if(value.isNotBlank()&&value !in text)text.add(value)
      }
    }
    return text.joinToString("\n").take(AiPolicy.MAX_TEXT)
  }
  suspend fun run(context:Context,config:AiConfig,workspace:String,instructions:String,control:MimiCallControl,
    onStatus:(String)->Unit,onUser:(String)->Unit,onFinalUser:(String)->Unit,onAssistant:(String)->Unit,onTurn:suspend (MimiCallTurn)->Unit)=MimiVoiceEngine.exclusive{
    coroutineScope{
      val model=MimiVoiceEngine.callModel(config.endpoint,workspace)
      val url=MimiVoiceEngine.endpoint(config,workspace,model)
      val manager=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
      val oldMode=manager.mode
      val previousDevice=manager.communicationDevice
      val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener{change->if(change<0)control.stop()}.build()
      if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw AiFailure("Không lấy được audio focus.")
      var player:MimiCallPlayback?=null
      var socket:WebSocket?=null
      val events=Channel<JSONObject>(128)
      val pcm=Channel<ByteArray>(192)
      val sound=Channel<Pair<Long,ByteArray>>(96)
      val ready=CompletableDeferred<Unit>()
      val failure=CompletableDeferred<Throwable>()
      try{
        manager.mode=AudioManager.MODE_IN_COMMUNICATION
        if(control.speaker.get())manager.availableCommunicationDevices.firstOrNull{it.type==android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}?.let{manager.setCommunicationDevice(it)}
        onStatus("Đang kết nối máy chủ Omni…")
        val playback=MimiCallPlayback();player=playback
        val ws=MimiVoiceEngine.client.newWebSocket(Request.Builder().url(url).header("Authorization","Bearer "+config.key).build(),object:WebSocketListener(){
          override fun onOpen(ws:WebSocket,response:Response){
            if(!ws.send(MimiVoiceEngine.event("session.update").put("session",session(instructions,model)).toString())){
              failure.complete(AiFailure("Không cấu hình được cuộc gọi."));control.stop()
            }
          }
          override fun onMessage(ws:WebSocket,text:String){
            try{
              val json=JSONObject(text)
              if(json.optString("type")=="session.updated")ready.complete(Unit)
              if(!events.trySend(json).isSuccess){failure.complete(AiFailure("Quá tải dữ liệu cuộc gọi."));control.stop()}
            }catch(_:Exception){failure.complete(AiFailure("Dữ liệu cuộc gọi không hợp lệ."));control.stop()}
          }
          override fun onFailure(ws:WebSocket,t:Throwable,response:Response?){
            response?.code?.let(MimiVoiceEngine::status)
            val http=response?.code
            val message=when(http){401,403->"API key chưa được cấp quyền Omni Realtime (HTTP "+http+").";429->"Omni đang giới hạn API (HTTP 429).";null->"Mất kết nối cuộc gọi.";else->"Kết nối Omni thất bại (HTTP "+http+")."}
            failure.complete(AiFailure(message));control.stop()
          }
          override fun onClosed(ws:WebSocket,code:Int,reason:String){
            if(code==1007&&reason.contains("rate limit",true))MimiVoiceEngine.status(429)
            failure.complete(AiFailure("Máy chủ đã ngắt cuộc gọi."));control.stop()
          }
        });socket=ws
        val failJob=launch{throw failure.await()}
        val input=launch(Dispatchers.IO){
          try{control.capture.stream(1800,communication=true){buffer,n->
            if(!control.muted.get()&&!pcm.trySend(buffer.copyOf(n)).isSuccess)throw AiFailure("Kết nối âm thanh quá chậm.")
          }}finally{pcm.close()}
        }
        val sendJob=launch{
          withTimeout(12_000){ready.await()}
          onStatus("Đã kết nối · Mimi đang chào…")
          if(!ws.send(greetingEvent().toString()))throw AiFailure("Không gửi được yêu cầu lời chào.")
          for(bytes in pcm){
            if(control.muted.get())continue
            if(ws.queueSize()>512_000||!ws.send(MimiVoiceEngine.event("input_audio_buffer.append").put("audio",Base64.encodeToString(bytes,Base64.NO_WRAP)).toString()))throw AiFailure("Không truyền được âm thanh.")
          }
        }
        val playJob=launch(Dispatchers.IO){
          for((epoch,bytes)in sound){
            var offset=0
            while(offset<bytes.size){
              ensureActive()
              val n=playback.write(epoch,bytes,offset)
              if(n<0)break
              if(n==0)delay(8)else offset+=n
            }
          }
        }
        val routeJob=launch{
          var old:Boolean?=null
          while(isActive){
            val speaker=control.speaker.get()
            if(old!=speaker){
              val deviceType=if(speaker)android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
              val device=manager.availableCommunicationDevices.firstOrNull{it.type==deviceType}
              if(device!=null)manager.setCommunicationDevice(device)else manager.clearCommunicationDevice()
              old=speaker
            }
            delay(150)
          }
        }
        // Bind each generated response to the committed user item. Never save partial words as final.
        val userFinal=linkedMapOf<String,String>()
        val responseUsers=linkedMapOf<String,String>()
        val responseOwners=linkedMapOf<String,String>()
        val pending=linkedMapOf<String,String>()
        val committedUsers=ArrayDeque<String>()
        var activeResponse=""
        var greetingPending=true
        val interrupted=hashSetOf<String>()
        val saved=hashSetOf<String>()
        suspend fun saveIfReady(id:String){
          val item=responseUsers[id]?:return
          val user=userFinal[item]?:return
          val answer=pending[id]?:return
          val owner=responseOwners[id]?:return
          if(user.isNotBlank()&&answer.isNotBlank()&&id !in interrupted&&saved.add(id)){
            onTurn(MimiCallTurn(owner,user,answer))
            pending.remove(id)
          }
        }
        val receive=launch{
          val spoken=StringBuilder()
          for(event in events){
            val type=event.optString("type")
            val id=event.optString("response_id")
            when(type){
              "session.created"->onStatus("Máy chủ đã kết nối · đang cấu hình âm thanh…")
              "error"->throw AiFailure(providerError(event))
              "input_audio_buffer.speech_stopped"->onStatus("Mimi đang hiểu câu nói…")
              "conversation.item.input_audio_transcription.failed"->onStatus("Chưa nhận dạng được câu nói. Bạn thử nói lại.")
              "input_audio_buffer.committed"->{val item=event.optString("item_id");if(item.isNotBlank()&&item !in committedUsers){committedUsers.addLast(item);if(committedUsers.size>100)committedUsers.removeFirst()}}
              "input_audio_buffer.speech_started"->{
                if(activeResponse.isNotBlank())interrupted.add(activeResponse)
                playback.interrupt()
                onFinalUser("");onUser("")
                onStatus("Đang nghe")
              }
              "conversation.item.input_audio_transcription.delta","conversation.item.input_audio_transcription.text"->{
                onUser((event.optString("text")+event.optString("stash")).take(AiPolicy.MAX_TEXT))
              }
              "conversation.item.input_audio_transcription.completed"->{
                val item=event.optString("item_id")
                val text=event.optString("transcript").take(AiPolicy.MAX_TEXT)
                if(item.isNotBlank()){userFinal[item]=text;onUser(text);onFinalUser(text)
                  responseUsers.filterValues{it==item}.keys.toList().forEach{saveIfReady(it)}
                }
              }
              "response.created"->{
                activeResponse=event.optJSONObject("response")?.optString("id").orEmpty()
                if(activeResponse.isNotBlank()){
                  if(greetingPending){greetingPending=false}else{responseUsers[activeResponse]=committedUsers.removeFirstOrNull().orEmpty();responseOwners[activeResponse]=ContinuousTimeline.owner()}
                }
                spoken.clear();onAssistant("");onStatus("Mimi đang trả lời")
              }
              "response.audio.delta"->if(id==activeResponse&&id !in interrupted){
                val audio=Base64.decode(event.optString("delta"),Base64.DEFAULT)
                if(audio.isNotEmpty()){
                  onStatus("Mimi đang nói")
                  if(!sound.trySend(playback.generation() to audio).isSuccess)throw AiFailure("Bộ đệm loa quá tải.")
                }
              }
              "response.audio_transcript.delta"->if(id==activeResponse&&id !in interrupted){
                spoken.append(event.optString("delta"));if(spoken.length>AiPolicy.MAX_TEXT)spoken.setLength(AiPolicy.MAX_TEXT);onAssistant(spoken.toString())
              }
              "response.audio_transcript.done"->if(id==activeResponse&&id !in interrupted){
                val transcript=event.optString("transcript").take(AiPolicy.MAX_TEXT)
                if(transcript.isNotBlank())onAssistant(transcript)
              }
              "response.done"->{
                val response=event.optJSONObject("response")?:continue
                val rid=response.optString("id")
                if(response.optString("status")=="completed"&&rid !in interrupted){
                  val text=responseText(response)
                  if(text.isNotBlank()){onAssistant(text);if(rid in responseUsers){pending[rid]=text;saveIfReady(rid)}}
                }
                if(activeResponse==rid){activeResponse="";onStatus("Đang nghe")}
              }
            }
          }
        }
        try{sendJob.join();onStatus("Đã kết thúc")}
        finally{
          control.stop();ws.cancel();events.cancel();sound.cancel();pcm.cancel()
          receive.cancel();playJob.cancel();routeJob.cancel();input.cancel();failJob.cancel()
        }
      }finally{
        control.stop();socket?.cancel();player?.close()
        runCatching{if(previousDevice!=null)manager.setCommunicationDevice(previousDevice)else manager.clearCommunicationDevice()}
        runCatching{manager.mode=oldMode};manager.abandonAudioFocusRequest(focus)
      }
    }
  }
}
