package com.hyperosplus.app.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import java.util.concurrent.atomic.AtomicReference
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

internal class MimiCallControl(val voice:String=MimiVoicePreferences.DEFAULT_VOICE,speed:Float=MimiVoicePreferences.DEFAULT_SPEED){
  val playbackSpeed=AtomicReference(MimiVoicePreferences.speed(speed))
  val capture=VoiceCapture()
  val muted=AtomicBoolean(false)
  val speaker=AtomicBoolean(false)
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
  private var requested=Float.NaN
  private var applied=1f
  @Synchronized fun speed()=applied
  init{if(track.state!=AudioTrack.STATE_INITIALIZED){track.release();throw AiFailure("Không khởi tạo được loa.")}}
  @Synchronized fun generation()=generation
  @Synchronized fun interrupt(){
    generation++
    if(!closed){runCatching{track.pause()};runCatching{track.flush()}}
  }
  @Synchronized fun write(epoch:Long,bytes:ByteArray,offset:Int,speed:Float):Int{
    if(closed||epoch!=generation)return -1
    val next=MimiVoicePreferences.speed(speed)
    if(track.playState!=AudioTrack.PLAYSTATE_PLAYING)track.play()
    if(requested!=next){
      requested=next
      applied=try{
        track.playbackParams=PlaybackParams().setSpeed(next).setPitch(1f).setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL)
        track.playbackParams.speed
      }catch(_:IllegalArgumentException){
        runCatching{track.playbackParams=PlaybackParams().setSpeed(1f).setPitch(1f)}
        runCatching{track.playbackParams.speed}.getOrDefault(1f)
      }catch(_:IllegalStateException){
        runCatching{track.playbackParams.speed}.getOrDefault(1f)
      }
    }
    val written=track.write(bytes,offset,bytes.size-offset,AudioTrack.WRITE_NON_BLOCKING)
    if(written<0)throw AiFailure("Không phát được âm thanh cuộc gọi ("+written+").")
    return written
  }
  @Synchronized override fun close(){if(!closed){interrupt();closed=true;track.release()}}
}
internal data class MimiCallTurn(val owner:String,val user:String,val assistant:String)
internal object MimiLiveCall{
  const val MODEL="qwen3.8-omni-flash-realtime"
  fun session(instructions:String,model:String=MODEL,voice:String=MimiVoicePreferences.DEFAULT_VOICE):JSONObject{
    val modern=model==MODEL
    val vad=if(modern) "semantic_vad_ec" else "server_vad"
    val detection=JSONObject().put("type",vad)
    if(!modern)detection.put("threshold",0.35).put("silence_duration_ms",700)
    val session=JSONObject().put("modalities",JSONArray().put("text").put("audio"))
      .put("voice",MimiVoicePreferences.voice(voice))
      .put("input_audio_transcription",JSONObject().put("model","qwen3-asr-flash-realtime"))
      .put("instructions",(MimiCallAgent.INSTRUCTIONS+"\n"+instructions.take(10000)+"\nĐối thoại tự nhiên, phản hồi mỗi lượt nói bằng tiếng Việt, mặc định nói ngắn gọn như cuộc gọi, không đọc định dạng Markdown. Hiểu trực tiếp âm thanh; bản chép lời tự động có thể sai. Không suy diễn ngôn ngữ từ lỗi bản chép lời.").take(12500))
      .put("tools",MimiCallAgent.tools())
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
  fun sessionEvent(instructions:String,model:String,voice:String)=MimiVoiceEngine.event("session.update").put("session",session(instructions,model,voice))
  /** Auto mode preserves a connected communication headset; explicit speaker toggle overrides it. */
  fun routeType(types:List<Int>,forceSpeaker:Boolean):Int?{
    val speaker=android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    if(forceSpeaker&&speaker in types)return speaker
    return listOf(android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
      android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
      android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,android.media.AudioDeviceInfo.TYPE_HEARING_AID,
      speaker,android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE).firstOrNull{it in types}
  }
  private fun route(manager:AudioManager,forceSpeaker:Boolean):Int?{
    val devices=manager.availableCommunicationDevices
    val type=routeType(devices.map{it.type},forceSpeaker)
    val current=manager.communicationDevice
    val target=devices.firstOrNull{it.type==type&&it.id==current?.id}?:devices.firstOrNull{it.type==type}
    if(target==null){manager.clearCommunicationDevice();return null}
    if(current?.id!=target.id&&!manager.setCommunicationDevice(target)){
      manager.clearCommunicationDevice()
      android.util.Log.w("MimiLiveCall","Communication route rejected type="+target.type)
      return null
    }
    return target.id
  }
  fun providerError(event:JSONObject,phase:String="phiên âm thanh"):String{
    val error=event.optJSONObject("error")
    val code=error?.optString("code").orEmpty().takeIf{it.matches(Regex("[A-Za-z0-9_.-]{1,80}"))}.orEmpty()
    val param=error?.optString("param").orEmpty().takeIf{it.matches(Regex("[A-Za-z0-9_.-]{1,80}"))}.orEmpty()
    val codeLabel=if(code.isNotEmpty()) " ("+code+")" else ""
    val paramLabel=if(param.isNotEmpty()) " · "+param else ""
    val message=error?.optString("message").orEmpty()
    val category=when{
      message.contains("permission",true)||message.contains("unauthorized",true)||message.contains("forbidden",true)->"Không đủ quyền truy cập."
      message.contains("quota",true)||message.contains("rate limit",true)->"Hạn mức API."
      message.contains("voice",true)->"Cấu hình giọng nói bị từ chối."
      message.contains("model",true)->"Kiểm tra model được cấp quyền."
      message.contains("parameter",true)||message.contains("invalid",true)->"Tham số phiên bị từ chối."
      else->"Máy chủ chưa cung cấp nguyên nhân cụ thể."
    }
    return "Omni lỗi tại "+phase+codeLabel+paramLabel+". "+category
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
    onStatus:(String)->Unit,onUser:(String)->Unit,onFinalUser:(String)->Unit,onAssistant:(String)->Unit,onPlaybackSpeed:(Float)->Unit={},onWorkStatus:(String)->Unit={},onWorkItems:(List<MimiCallWork>)->Unit={},onWorkSnapshot:()->String={""},onAgentTask:suspend (String,(MimiCallProgress)->Unit)->String={_,_->"Agent chưa được kết nối."},onTurn:suspend (MimiCallTurn)->Unit)=MimiVoiceEngine.exclusive{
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
      val progressSpeech=MimiProgressSpeech(context)
      var player:MimiCallPlayback?=null
      var socket:WebSocket?=null
      val events=Channel<JSONObject>(1024)
      val pcm=Channel<ByteArray>(192)
      // Bound by PCM bytes rather than chunk count: providers emit different chunk sizes.
      val sound=Channel<Pair<Long,ByteArray>>(Channel.UNLIMITED)
      val queuedSound=java.util.concurrent.atomic.AtomicInteger(0)
      val queuedBytes=java.util.concurrent.atomic.AtomicInteger(0)
      fun releaseSound(bytes:ByteArray){queuedBytes.addAndGet(-bytes.size);queuedSound.decrementAndGet()}
      fun queueSound(epoch:Long,bytes:ByteArray):Boolean{
        if(bytes.isEmpty()||bytes.size%2!=0||bytes.size>8*1024*1024)return false
        if(queuedBytes.addAndGet(bytes.size)>8*1024*1024){queuedBytes.addAndGet(-bytes.size);return false}
        queuedSound.incrementAndGet()
        if(sound.trySend(epoch to bytes).isSuccess)return true
        releaseSound(bytes);return false
      }
      fun clearQueuedSound(){while(true){val item=sound.tryReceive().getOrNull()?:break;releaseSound(item.second)}}
      val lastPcmWrite=java.util.concurrent.atomic.AtomicLong(0)
      val ready=CompletableDeferred<Unit>()
      val configured=AtomicBoolean(false)
      val phase=AtomicReference("kết nối WebSocket")
      val failure=CompletableDeferred<Throwable>()
      val firstAudio=CompletableDeferred<Unit>()
      val firstPlayback=CompletableDeferred<Unit>()
      try{
        manager.mode=AudioManager.MODE_IN_COMMUNICATION
        route(manager,control.speaker.get())
        onStatus("Đang kết nối máy chủ Omni…")
        val playback=MimiCallPlayback();player=playback
        val ws=MimiVoiceEngine.client.newWebSocket(Request.Builder().url(url).header("Authorization","Bearer "+config.key).build(),object:WebSocketListener(){
          override fun onOpen(ws:WebSocket,response:Response){android.util.Log.i("MimiLiveCall","WebSocket open; awaiting session.created; model="+model)}
          override fun onMessage(ws:WebSocket,text:String){
            try{
              val json=JSONObject(text)
              when(json.optString("type")){
                "session.created"->if(configured.compareAndSet(false,true)){
                  phase.set("session.update")
                  if(!ws.send(sessionEvent(instructions,model,control.voice).toString()))failure.complete(AiFailure("Không cấu hình được cuộc gọi."))
                }
                "session.updated"->if(configured.get()){phase.set("nhận giọng nói");android.util.Log.i("MimiLiveCall","session.updated");ready.complete(Unit)}
              }
              if(!events.trySend(json).isSuccess){failure.complete(AiFailure("Quá tải dữ liệu cuộc gọi."));control.stop()}
            }catch(_:Exception){failure.complete(AiFailure("Dữ liệu cuộc gọi không hợp lệ."));control.stop()}
          }
          override fun onFailure(ws:WebSocket,t:Throwable,response:Response?){
            response?.code?.let(MimiVoiceEngine::status)
            val http=response?.code
            val message=when(http){401,403->"Omni từ chối xác thực hoặc quyền truy cập (HTTP "+http+").";429->"Omni đang giới hạn API (HTTP 429).";null->"Mất kết nối cuộc gọi.";else->"Kết nối Omni thất bại (HTTP "+http+")."}
            failure.complete(AiFailure(message));control.stop()
          }
          override fun onClosed(ws:WebSocket,code:Int,reason:String){
            if(code==1007&&reason.contains("rate limit",true))MimiVoiceEngine.status(429)
            failure.complete(AiFailure("Máy chủ đã ngắt cuộc gọi."));control.stop()
          }
        });socket=ws
        val failJob=launch{throw failure.await()}
        val input=launch(Dispatchers.IO){
          try{ready.await();control.capture.stream(1800,communication=true){buffer,n->
            if(!control.muted.get()&&!pcm.trySend(buffer.copyOf(n)).isSuccess)throw AiFailure("Kết nối âm thanh quá chậm.")
          }}finally{pcm.close()}
        }
        val sendJob=launch{
          if(withTimeoutOrNull(12_000){ready.await();true}!=true)throw AiFailure("Omni quá thời gian tại "+phase.get()+". Chưa xác nhận phiên âm thanh.")
          onStatus("Đã kết nối · Bạn nói đi…")
          for(bytes in pcm){
            if(control.muted.get())continue
            if(ws.queueSize()>512_000||!ws.send(MimiVoiceEngine.event("input_audio_buffer.append").put("audio",Base64.encodeToString(bytes,Base64.NO_WRAP)).toString()))throw AiFailure("Không truyền được âm thanh.")
          }
        }
        val playJob=launch(Dispatchers.IO){
          var lastReported=Float.NaN
          for((epoch,bytes)in sound){
            try{
            var offset=0
            while(offset<bytes.size){
              ensureActive()
              val n=playback.write(epoch,bytes,offset,control.playbackSpeed.get())
              if(n<0)break
              val actual=playback.speed()
              if(actual!=lastReported){lastReported=actual;withContext(Dispatchers.Main.immediate){onPlaybackSpeed(actual)}}
              if(n==0)delay(8)else{offset+=n;lastPcmWrite.set(android.os.SystemClock.elapsedRealtime());if(firstPlayback.complete(Unit))android.util.Log.i("MimiLiveCall","First PCM accepted by AudioTrack")}
            }
            }finally{releaseSound(bytes)}
          }
        }
        val routeJob=launch{
          var old:Boolean?=null
          var oldDevices:List<Int> = emptyList()
          while(isActive){
            val speaker=control.speaker.get()
            val devices=manager.availableCommunicationDevices.map{it.id}.sorted()
            if(old!=speaker||devices!=oldDevices){
              val chosen=route(manager,speaker)
              android.util.Log.i("MimiLiveCall","Audio route selected="+(chosen!=null)+" type="+manager.communicationDevice?.type)
              old=speaker;oldDevices=devices
            }
            delay(300)
          }
        }
        // Bind each generated response to the committed user item. Never save partial words as final.
        val userFinal=linkedMapOf<String,String>()
        val responseUsers=linkedMapOf<String,String>()
        val responseOwners=linkedMapOf<String,String>()
        val pending=linkedMapOf<String,String>()
        val committedUsers=ArrayDeque<String>()
        var activeResponse=""
        var audioSkippedResponse=""
        var waitingPlaybackTail=false
        var userSpeaking=false
        var waitingUserResponse=false
        var continuationPending=false
        var waitingSince=0L
        var continuationSince=0L
        var continuationTimedOut=false
        val toolResponses=hashSetOf<String>()
        val seenCalls=hashSetOf<String>()
        val pendingCalls=linkedMapOf<String,MutableList<JSONObject>>()
        val results=ArrayDeque<Pair<String,String>>()
        val runningTools=linkedSetOf<String>()
        val activeQuestions=linkedMapOf<String,String>()
        val toolJobs=mutableListOf<Job>()
        val work=linkedMapOf<String,MimiCallWork>()
        val pendingSpeech=ArrayDeque<Pair<String,String>>()
        var lastSpokenAt=0L
        val progressPrefs=context.getSharedPreferences("agent_web_prefs",Context.MODE_PRIVATE)
        val cloudCache=linkedMapOf<String,ByteArray>()
        val cloudAttempts=hashSetOf<String>()
        var cloudUnavailable=false
        val announcedEvidence=hashSetOf<String>()
        var cloudJob:Job?=null
        var cloudGeneration=0L
        fun cancelCloud(){cloudGeneration++;cloudJob?.cancel();cloudJob=null}
        fun publishItems(){
          while(work.size>12){val key=work.values.firstOrNull{it.finished}?.id?:break;work.remove(key)}
          onWorkItems(work.values.toList())
        }
        fun publishProgress(callId:String,update:MimiCallProgress){
          val old=work[callId]?:return
          if(old.finished)return
          work[callId]=old.copy(status=update.status,preview=update.preview,evidence=update.evidence)
          publishItems()
          onWorkStatus(if(runningTools.size>1)runningTools.size.toString()+" công việc · "+update.status else update.status)
          if(update.evidenceSpeech.isNotBlank()&&announcedEvidence.add(callId+"\n"+update.evidenceSpeech)){
            pendingSpeech.removeAll{it.first==callId&&it.second.startsWith(MimiCallAgent.PRELIMINARY)}
            if(pendingSpeech.size>=8)pendingSpeech.removeFirst()
            pendingSpeech.addFirst(callId to update.evidenceSpeech)
          }
          if(old.status!=update.status||android.os.SystemClock.elapsedRealtime()-lastSpokenAt>=15_000){
            // Coalesce repeated updates per job, retain meaningful progress across concurrent jobs.
            if(pendingSpeech.none{it.first==callId&&it.second==update.status}){
              if(pendingSpeech.size>=8)pendingSpeech.removeFirst()
              pendingSpeech.addLast(callId to update.status)
            }
          }
        }
        fun speakIfIdle(){
          while(pendingSpeech.isNotEmpty()&&pendingSpeech.first().first !in runningTools)pendingSpeech.removeFirst()
          val message=pendingSpeech.firstOrNull()?.second?:return
          val now=android.os.SystemClock.elapsedRealtime()
          if(userSpeaking||waitingUserResponse||activeResponse.isNotBlank()||continuationPending||
            queuedSound.get()>0||now-lastPcmWrite.get()<400||now-lastSpokenAt<2500||progressSpeech.speaking())return
          val useCloud=progressPrefs.getBoolean("call_omni_progress",true)&&!cloudUnavailable
          if(!useCloud&&cloudJob!=null)cancelCloud()
          if(cloudJob!=null)return
          if(useCloud){
            val cached=cloudCache[message]
            if(cached!=null){
              if(queueSound(playback.generation(),cached)){pendingSpeech.removeFirst();lastSpokenAt=now}
              return
            }
            if(cloudAttempts.size<16&&cloudAttempts.add(message)){
              val (callId,phrase)=pendingSpeech.removeFirst()
              val generation=++cloudGeneration
              cloudJob=launch{
                val pcm=try{MimiOmniProgressSpeech.synthesize(config,phrase,control.voice)}catch(e:CancellationException){throw e}catch(_:Exception){null}
                events.send(JSONObject().put("type","mimi.progress.audio").put("generation",generation)
                  .put("call_id",callId).put("phrase",phrase).put("pcm",pcm?:JSONObject.NULL))
              }
              return
            }
          }
          // Do not send source-bearing text to a different TTS provider.
          if(message.startsWith(MimiCallAgent.PRELIMINARY)){pendingSpeech.removeFirst();return}
          if(progressSpeech.say(message,control.playbackSpeed.get())){pendingSpeech.removeFirst();lastSpokenAt=now}
        }
        val tickJob=launch{while(isActive){delay(350);events.trySend(JSONObject().put("type","mimi.tick"))}}
        fun flushResults(){
          if(userSpeaking||waitingUserResponse||activeResponse.isNotBlank()||continuationPending||continuationTimedOut||results.isEmpty()||queuedSound.get()>0||android.os.SystemClock.elapsedRealtime()-lastPcmWrite.get()<350)return
          progressSpeech.stop();cancelCloud();pendingSpeech.removeAll{it.first !in runningTools}
          while(results.isNotEmpty()){
            val (callId,result)=results.removeFirst()
            if(!ws.send(MimiCallAgent.output(callId,result).toString()))throw AiFailure("Không chuyển được kết quả agent vào cuộc gọi.")
          }
          continuationPending=true;continuationSince=android.os.SystemClock.elapsedRealtime()
          if(!ws.send(MimiVoiceEngine.event("response.create").toString()))throw AiFailure("Không tạo được phản hồi từ kết quả agent.")
        }
        fun launchTool(event:JSONObject){
          val callId=event.optString("call_id")
          if(MimiCallAgent.clockCall(event)){
            results.addLast(callId to ContextualWeb.clock());return
          }
          if(MimiCallAgent.statusCall(event)){
            results.addLast(callId to MimiCallAgent.statusOutput(work.values.toList(),onWorkSnapshot()));return
          }
          val question=MimiCallAgent.question(event)
          if(question==null||runningTools.size>=4){
            results.addLast(callId to if(question==null)"Yêu cầu công cụ không hợp lệ." else "Đang có nhiều công việc.")
            return
          }
          val normalized=SessionRecall.normalize(question)
          if(normalized in activeQuestions.values){results.addLast(callId to "Câu hỏi này đã có agent đang xử lý; không khởi chạy lại.");return}
          runningTools.add(callId);activeQuestions[callId]=normalized
          work[callId]=MimiCallWork(callId,question,"Đã nhận yêu cầu.");publishItems()
          toolJobs.removeAll{it.isCompleted}
          toolJobs.add(launch{
            val result=try{onAgentTask(question){update->publishProgress(callId,update)}}
              catch(e:CancellationException){throw e}
              catch(_:Exception){"Agent không hoàn tất được công việc."}
            events.send(JSONObject().put("type","mimi.agent.result").put("call_id",callId).put("result",result.take(18000)))
          })
        }
        val audioWatch=launch{
          firstAudio.await()
          if(withTimeoutOrNull(5_000){firstPlayback.await();true}!=true)onStatus("Omni đã gửi âm thanh nhưng chưa phát được. Kiểm tra đầu ra âm thanh.")
        }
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
              "error"->{val detail=providerError(event,phase.get());android.util.Log.w("MimiLiveCall",detail);throw AiFailure(detail)}
              "input_audio_buffer.speech_stopped"->{userSpeaking=false;waitingUserResponse=true;waitingSince=android.os.SystemClock.elapsedRealtime();phase.set("xử lý lời nói");onStatus("Mimi đang hiểu câu nói…")}
              "conversation.item.input_audio_transcription.failed"->{waitingUserResponse=false;onStatus("Chưa nhận dạng được câu nói. Bạn thử nói lại.");flushResults()}
              "input_audio_buffer.committed"->{val item=event.optString("item_id");if(item.isNotBlank()&&item !in committedUsers){committedUsers.addLast(item);if(committedUsers.size>100)committedUsers.removeFirst()}}
              "input_audio_buffer.speech_started"->{
                userSpeaking=true;waitingUserResponse=false;waitingPlaybackTail=false;progressSpeech.stop();cancelCloud()
                if(activeResponse.isNotBlank())interrupted.add(activeResponse)
                playback.interrupt();clearQueuedSound()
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
                progressSpeech.stop();cancelCloud();waitingUserResponse=false
                activeResponse=event.optJSONObject("response")?.optString("id").orEmpty()
                audioSkippedResponse="";waitingPlaybackTail=false
                if(activeResponse.isNotBlank()){
                  if(continuationPending||continuationTimedOut&&committedUsers.isEmpty()){toolResponses.add(activeResponse);continuationPending=false;continuationTimedOut=false}
                  else{responseUsers[activeResponse]=committedUsers.removeFirstOrNull().orEmpty();responseOwners[activeResponse]=ContinuousTimeline.callOwner()}
                }
                phase.set("tạo phản hồi");spoken.clear();onAssistant("");onStatus("Mimi đang trả lời")
              }
              "response.function_call_arguments.done"->{
                val callId=event.optString("call_id")
                if(callId.isNotBlank()&&seenCalls.add(callId)){
                  toolResponses.add(id)
                  pendingCalls.getOrPut(id){mutableListOf()}.add(event)
                }
              }
              "mimi.tick"->{
                val now=android.os.SystemClock.elapsedRealtime()
                if(waitingPlaybackTail&&queuedSound.get()==0&&now-lastPcmWrite.get()>500&&!userSpeaking&&activeResponse.isBlank()){waitingPlaybackTail=false;onStatus("Đang nghe")}
                if(waitingUserResponse&&now-waitingSince>=20_000){
                  waitingUserResponse=false;onStatus("Chưa nhận được phản hồi giọng nói. Bạn có thể nói tiếp.")
                }
                if(continuationPending&&now-continuationSince>=20_000){
                  continuationPending=false;continuationTimedOut=true
                  onWorkStatus("Chưa nhận được giọng đọc kết quả; xem nội dung trong chat.")
                }
                flushResults();speakIfIdle()
              }
              "mimi.progress.audio"->{
                if(event.optLong("generation")!=cloudGeneration)continue
                cloudJob=null
                val phrase=event.optString("phrase")
                val audio=event.opt("pcm") as? ByteArray
                if(audio!=null)cloudCache[phrase]=audio else if(!phrase.startsWith(MimiCallAgent.PRELIMINARY))cloudUnavailable=true
                if(event.optString("call_id") in runningTools){
                  if(pendingSpeech.size>=8)pendingSpeech.removeLast()
                  pendingSpeech.addFirst(event.optString("call_id") to phrase)
                  if(results.isEmpty())speakIfIdle()
                }
              }
              "mimi.agent.result"->{
                val callId=event.optString("call_id");runningTools.remove(callId);activeQuestions.remove(callId)
                val result=event.optString("result")
                results.addLast(callId to result)
                work[callId]?.let{work[callId]=it.copy(status="Agent đã phản hồi.",preview=result.take(1600),finished=true,evidence="")};publishItems()
                onWorkStatus(if(runningTools.isEmpty())"Agent đã phản hồi." else "Còn "+runningTools.size+" công việc đang xử lý.")
                flushResults()
              }
              "response.audio.delta"->if(id==activeResponse&&id !in interrupted){
                val audio=Base64.decode(event.optString("delta"),Base64.DEFAULT)
                if(audio.isNotEmpty()){
                  if(firstAudio.complete(Unit))android.util.Log.i("MimiLiveCall","First response.audio.delta received")
                  if(id!=audioSkippedResponse)onStatus("Mimi đang nói")
                  if(id!=audioSkippedResponse&&!queueSound(playback.generation(),audio)){
                    audioSkippedResponse=id
                    playback.interrupt();clearQueuedSound()
                    onStatus("Lượt âm thanh quá dài; vẫn giữ cuộc gọi và hiển thị nội dung.")
                  }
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
                  MimiCallAgent.completedCalls(response).forEach{item->
                    if(seenCalls.add(item.optString("call_id"))){toolResponses.add(rid);pendingCalls.getOrPut(rid){mutableListOf()}.add(item)}
                  }
                  val text=responseText(response)
                  if(text.isNotBlank()){onAssistant(text);if(rid in responseUsers&&rid !in toolResponses){pending[rid]=text;saveIfReady(rid)}}
                }
                if(response.optString("status")=="failed")throw AiFailure(providerError(response.optJSONObject("status_details")?:JSONObject(),"tạo phản hồi"))
                if(activeResponse==rid){activeResponse="";continuationTimedOut=false;waitingPlaybackTail=audioSkippedResponse!=rid&&queuedSound.get()>0;phase.set("nhận giọng nói");onStatus(if(audioSkippedResponse==rid)"Lượt âm thanh bị gián đoạn · bạn có thể nói tiếp" else if(queuedSound.get()>0)"Mimi đang nói" else "Đang nghe")}
                if(response.optString("status")=="completed"&&rid !in interrupted)pendingCalls.remove(rid)?.forEach{launchTool(it)}else pendingCalls.remove(rid)
                flushResults()
              }
            }
          }
        }
        try{sendJob.join();onStatus("Đã kết thúc")}
        finally{
          tickJob.cancel();cancelCloud();toolJobs.forEach{it.cancel()};control.stop();ws.cancel();events.cancel();clearQueuedSound();sound.cancel();pcm.cancel()
          receive.cancel();playJob.cancel();routeJob.cancel();input.cancel();failJob.cancel();audioWatch.cancel()
        }
      }finally{
        progressSpeech.close();control.stop();socket?.cancel();player?.close()
        runCatching{if(previousDevice!=null)manager.setCommunicationDevice(previousDevice)else manager.clearCommunicationDevice()}
        runCatching{manager.mode=oldMode};manager.abandonAudioFocusRequest(focus)
      }
    }
  }
}
