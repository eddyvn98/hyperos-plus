package com.hyperosplus.app.assist

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

class ContextAssistService : VoiceInteractionService() {
  override fun onReady() {
    super.onReady()
    // This first version deliberately does not request screenshots.
    setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
  }
}
class ContextSessionService : VoiceInteractionSessionService() {
  override fun onNewSession(args: Bundle?): VoiceInteractionSession = ContextSession(this)
}

/** Required metadata component; no background microphone or hotword support.
 * The existing in-app DashScope microphone remains the actual voice input route.
 */
class ContextRecognitionService : RecognitionService() {
  override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
    listener?.error(SpeechRecognizer.ERROR_CLIENT)
  }
  override fun onStopListening(listener: Callback?) {}
  override fun onCancel(listener: Callback?) {}
}
