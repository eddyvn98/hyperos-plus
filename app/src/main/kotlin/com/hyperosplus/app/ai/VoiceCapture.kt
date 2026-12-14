package com.hyperosplus.app.ai

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/** Foreground, explicit, bounded microphone capture. No file or background service. */
internal class VoiceCapture {
  private val stop = AtomicBoolean(false)
  private val discard = AtomicBoolean(false)
  fun finish() { stop.set(true) }
  fun cancel() { discard.set(true); stop.set(true) }

  @SuppressLint("MissingPermission")
  fun record(onPcm:((ByteArray,Int)->Unit)?=null,maxSeconds:Int=AiPolicy.MAX_AUDIO_SECONDS): ByteArray? {
    val rate = 16_000
    val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    require(minimum > 0)
    val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
      AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum * 2, 4096))
    try {
      check(recorder.state == AudioRecord.STATE_INITIALIZED)
      if (stop.get()) return null
      recorder.startRecording()
      val output = ByteArrayOutputStream()
      val buffer = ByteArray(2048)
      val limit = rate * 2 * maxSeconds
      val end = android.os.SystemClock.elapsedRealtime() + maxSeconds * 1000L
      while (!stop.get() && output.size() < limit && android.os.SystemClock.elapsedRealtime() < end) {
        val n = recorder.read(buffer, 0, minOf(buffer.size, limit - output.size()))
        if (n < 0) throw AiFailure("Không đọc được microphone.")
        if (n > 0) {output.write(buffer, 0, n);onPcm?.invoke(buffer,n)}
      }
      val pcm = output.toByteArray()
      if (discard.get() || pcm.size < 3200) return null
      return wav(pcm, rate)
    } finally {
      runCatching { recorder.stop() }
      recorder.release()
    }
  }

  private fun wav(pcm: ByteArray, rate: Int): ByteArray = ByteBuffer
    .allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
    .put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray())
    .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(rate).putInt(rate * 2)
    .putShort(2.toShort()).putShort(16.toShort()).put("data".toByteArray()).putInt(pcm.size)
    .put(pcm).array()
}
