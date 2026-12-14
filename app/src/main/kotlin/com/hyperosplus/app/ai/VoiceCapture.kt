package com.hyperosplus.app.ai

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/** One foreground microphone owner; streaming never allocates an entire WAV. */
internal class VoiceCapture {
  private val stop=AtomicBoolean(false)
  private val discard=AtomicBoolean(false)
  fun finish(){stop.set(true)}
  fun cancel(){discard.set(true);stop.set(true)}
  @SuppressLint("MissingPermission")
  fun stream(maxSeconds:Int,communication:Boolean=false,onPcm:(ByteArray,Int)->Unit){
    val rate=16_000
    require(maxSeconds in 1..3600)
    val minimum=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
    require(minimum>0)
    val source=if(communication)MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC
    val recorder=AudioRecord(source,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(minimum*2,4096))
    var echo:AcousticEchoCanceler?=null
    var noise:NoiseSuppressor?=null
    try{
      check(recorder.state==AudioRecord.STATE_INITIALIZED)
      if(stop.get())return
      if(communication){
        if(AcousticEchoCanceler.isAvailable())echo=runCatching{AcousticEchoCanceler.create(recorder.audioSessionId)?.apply{enabled=true}}.getOrNull()
        if(NoiseSuppressor.isAvailable())noise=runCatching{NoiseSuppressor.create(recorder.audioSessionId)?.apply{enabled=true}}.getOrNull()
      }
      recorder.startRecording()
      check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING)
      val buffer=ByteArray(2048)
      val end=android.os.SystemClock.elapsedRealtime()+maxSeconds*1000L
      while(!stop.get()&&android.os.SystemClock.elapsedRealtime()<end){
        val n=recorder.read(buffer,0,buffer.size)
        if(n<0)throw AiFailure("Không đọc được microphone.")
        if(n>0&&!discard.get())onPcm(buffer,n)
      }
    }finally{
      runCatching{recorder.stop()};echo?.release();noise?.release();recorder.release()
    }
  }
  fun record(onPcm:((ByteArray,Int)->Unit)?=null,maxSeconds:Int=AiPolicy.MAX_AUDIO_SECONDS):ByteArray?{
    val out=ByteArrayOutputStream()
    stream(maxSeconds){b,n->out.write(b,0,n);onPcm?.invoke(b,n)}
    val pcm=out.toByteArray()
    if(discard.get()||pcm.size<3200)return null
    return ByteBuffer.allocate(44+pcm.size).order(ByteOrder.LITTLE_ENDIAN)
      .put("RIFF".toByteArray()).putInt(36+pcm.size).put("WAVEfmt ".toByteArray())
      .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(16000).putInt(32000)
      .putShort(2.toShort()).putShort(16.toShort()).put("data".toByteArray()).putInt(pcm.size).put(pcm).array()
  }
}
