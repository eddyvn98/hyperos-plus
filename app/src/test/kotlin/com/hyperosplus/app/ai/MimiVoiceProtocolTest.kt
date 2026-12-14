package com.hyperosplus.app.ai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MimiVoiceProtocolTest{
  @Test fun existingWorkspaceIsReusedAndBareIdIsAccepted(){
    val host="llm-demo.ap-southeast-1.maas.aliyuncs.com"
    assertEquals(host,MimiVoiceEngine.workspaceInput("llm-demo"))
    assertEquals(host,MimiVoiceEngine.resolveHost("https://"+host+"/compatible-mode/v1",""))
    assertEquals(host,MimiVoiceEngine.resolveHost(AiPolicy.DEFAULT_ENDPOINT,host))
    assertNull(MimiVoiceEngine.workspaceInput("evil.example"))
  }
  @Test fun keyOnlyUsesSharedHostAndCompatibleOmni(){
    assertEquals("dashscope-intl.aliyuncs.com",MimiVoiceEngine.resolveHost(AiPolicy.DEFAULT_ENDPOINT))
    assertEquals("qwen3.5-omni-flash-realtime",MimiVoiceEngine.callModel(AiPolicy.DEFAULT_ENDPOINT))
    assertEquals("qwen3.8-omni-flash-realtime",MimiVoiceEngine.callModel(AiPolicy.DEFAULT_ENDPOINT,"demo.ap-southeast-1.maas.aliyuncs.com"))
    assertNull(MimiVoiceEngine.resolveHost("https://evil.example/compatible-mode/v1"))
    assertEquals("server_vad",MimiLiveCall.session("Mimi","qwen3.5-omni-flash-realtime").getJSONObject("turn_detection").getString("type"))
  }
  @Test fun workspaceValidationRejectsUntrustedHostsAndQueries(){
    val host="demo.ap-southeast-1.maas.aliyuncs.com"
    assertEquals(host,MimiVoiceEngine.host(host))
    assertEquals(host,MimiVoiceEngine.host("wss://"+host+"/api-ws/v1/realtime"))
    assertNull(MimiVoiceEngine.host("wss://"+host+".evil.example"))
    assertNull(MimiVoiceEngine.host("wss://"+host+"/api-ws/v1/realtime?token=x"))
    assertNull(MimiVoiceEngine.host("https://dashscope-intl.aliyuncs.com/compatible-mode/v1"))
  }
  @Test fun omniSessionRequestsAudioAndFinalUserTranscript(){
    val session=MimiLiveCall.session("Mimi")
    assertEquals("semantic_vad_ec",session.getJSONObject("turn_detection").getString("type"))
    assertEquals("qwen3-asr-flash-realtime",session.getJSONObject("input_audio_transcription").getString("model"))
    assertEquals(16000,session.getJSONObject("audio").getJSONObject("input").getJSONObject("format").getInt("sample_rate"))
    assertEquals(24000,session.getJSONObject("audio").getJSONObject("output").getJSONObject("format").getInt("sample_rate"))
  }
  @Test fun sharedOmniUsesLegacyAudioFieldsAndVad(){
    val session=MimiLiveCall.session("Mimi","qwen3.5-omni-flash-realtime")
    assertEquals("pcm",session.getString("input_audio_format"))
    assertEquals("pcm",session.getString("output_audio_format"))
    assertFalse(session.has("audio"))
    assertEquals(700,session.getJSONObject("turn_detection").getInt("silence_duration_ms"))
    assertFalse(session.getString("instructions").contains("chủ động chào"))
    assertEquals("session.update",MimiLiveCall.sessionEvent("Mimi","qwen3.5-omni-flash-realtime","Tina").getString("type"))
    assertFalse(MimiCallControl().speaker.get())
  }
  @Test fun autoRoutePrefersHeadsetAndExplicitSpeakerOverrides(){
    val speaker=android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    val earpiece=android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
    val bt=android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
    val wired=android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
    assertEquals(bt,MimiLiveCall.routeType(listOf(speaker,earpiece,bt),false))
    assertEquals(wired,MimiLiveCall.routeType(listOf(speaker,earpiece,wired),false))
    assertEquals(speaker,MimiLiveCall.routeType(listOf(speaker,bt),true))
    assertEquals(speaker,MimiLiveCall.routeType(listOf(speaker,earpiece),false))
  }
  @Test fun voiceAndSpeedPreferencesAreValidated(){
    assertEquals(2f,MimiVoicePreferences.DEFAULT_SPEED)
    assertEquals(2f,MimiVoicePreferences.speed(Float.NaN))
    assertEquals(1.25f,MimiVoicePreferences.speed(1.25f))
    assertEquals("Tina",MimiVoicePreferences.voice("unsupported"))
    val old=MimiLiveCall.session("Mimi","qwen3.5-omni-flash-realtime","Hana")
    assertEquals("Hana",old.getString("voice"))
    val modern=MimiLiveCall.session("Mimi",MimiLiveCall.MODEL,"Andre")
    assertEquals("Andre",modern.getString("voice"))
    assertFalse(modern.getJSONObject("audio").getJSONObject("output").has("voice"))
    assertEquals(2f,MimiCallControl().playbackSpeed.get())
  }
  @Test fun commonErrorDoesNotClaimMissingPermission(){
    val event=JSONObject("""{"error":{"code":"COMMON_ERROR","message":"internal error"}}""")
    val result=MimiLiveCall.providerError(event,"session.update")
    assertTrue(result.contains("session.update"))
    assertTrue(result.contains("COMMON_ERROR"))
    assertFalse(result.contains("Không đủ quyền"))
  }
  @Test fun responseExtractsTranscriptOnlyFromMessageItems(){
    val response=JSONObject("""{"output":[{"type":"function_call","arguments":"ignore"},{"type":"message","content":[{"type":"audio","transcript":"Xin chào"},{"type":"text","text":"Xin chào"}]}]}""")
    assertEquals("Xin chào",MimiLiveCall.responseText(response))
    assertEquals("",MimiLiveCall.responseText(JSONObject()))
  }
}
