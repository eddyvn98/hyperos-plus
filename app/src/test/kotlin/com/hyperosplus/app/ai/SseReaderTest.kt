package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class SseReaderTest {
  @Test fun textAndUsageAndDone() {
    val raw = """
      data: {"choices":[{"delta":{"reasoning_content":"private","content":"Hello"}}]}
      
      data: {"choices":[],"usage":{"total_tokens":7}}
      
      data: [DONE]
    """.trimIndent()
    val reader = SseReader(raw.byteInputStream())
    assertEquals(StreamUpdate.Delta("Hello"), reader.next())
    assertEquals(StreamUpdate.Usage(7), reader.next())
    assertEquals(StreamUpdate.Done, reader.next())
    assertNull(reader.next())
  }
  @Test fun ignoresReasoningAndKeepalive() {
    val reader = (": ping\ndata: {\"choices\":[{\"delta\":{\"reasoning_content\":\"hidden\"}}]}\ndata: [DONE]").byteInputStream()
    assertEquals(StreamUpdate.Done, SseReader(reader).next())
  }
  @Test(expected = AiFailure::class)
  fun refusesTruncatedCompletion(){
    val raw="""
      data: {"choices":[{"delta":{"content":"partial"},"finish_reason":"length"}]}
      data: [DONE]
    """.trimIndent()
    val reader=SseReader(raw.byteInputStream());assertEquals(StreamUpdate.Delta("partial"),reader.next());reader.next()
  }
  @Test fun acceptsExplicitStop(){
    val raw="""
      data: {"choices":[{"delta":{},"finish_reason":"stop"}]}
      data: [DONE]
    """.trimIndent()
    assertEquals(StreamUpdate.Done,SseReader(raw.byteInputStream()).next())
  }
  @Test(expected = IllegalArgumentException::class)
  fun rejectsHugeLine() { SseReader(("data: " + "a".repeat(128_001)).byteInputStream()).next() }
  @Test fun assemblesMultipleNativeCallsAndPreservesIds() {
    val raw = """
      data: {"choices":[{"delta":{"reasoning_content":"private "}}]}
      data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_open","type":"function","function":{"name":"open_app","arguments":"{\"name\":\"Za"}}]}}]}
      data: {"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call_remind","type":"function","function":{"name":"remind","arguments":"{\"minutes\":5,\"label\":\"water\"}"}},{"index":0,"function":{"arguments":"lo\"}"}}]}}]}
      data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}]}
      data: {"choices":[],"usage":{"total_tokens":21}}
      data: [DONE]
    """.trimIndent()
    val reader = SseReader(raw.byteInputStream(), allowTools = true)
    assertNull(reader.completedToolChoice())
    assertEquals(StreamUpdate.Usage(21),reader.next())
    assertEquals(StreamUpdate.Done,reader.next())
    val choice = checkNotNull(reader.completedToolChoice())
    val message = choice.getJSONObject("message")
    val calls = message.getJSONArray("tool_calls")
    assertEquals("call_open",calls.getJSONObject(0).getString("id"))
    assertEquals("call_remind",calls.getJSONObject(1).getString("id"))
    assertEquals("private ",message.getString("reasoning_content"))
    val actions = DashScopeClient.parsePhoneToolCalls(choice)
    assertEquals(listOf(PhoneAction.OpenApp("Zalo"),PhoneAction.Remind(5,"water")),actions)
    val batch = PhoneToolBatch(message,actions)
    val result = batch.resultMessage(1,org.json.JSONObject().put("status","ok"))
    assertEquals("tool",result.getString("role"))
    assertEquals("call_remind",result.getString("tool_call_id"))
    assertEquals("ok",org.json.JSONObject(result.getString("content")).getString("status"))
  }

  @Test fun ordinaryTextCannotBecomeAnAction() {
    val raw = """
      data: {"choices":[{"delta":{"content":"{\"tool\":\"open_app\",\"name\":\"Zalo\"}","tool_calls":[]}}]}
      data: {"choices":[{"delta":{},"finish_reason":"stop"}]}
      data: [DONE]
    """.trimIndent()
    val reader = SseReader(raw.byteInputStream(), allowTools = true)
    assertTrue(reader.next() is StreamUpdate.Delta)
    assertEquals(StreamUpdate.Done,reader.next())
    assertNull(reader.completedToolChoice())
  }

  @Test fun toleratesEmptyToolArraysInOrdinaryChat() {
    val raw = """
      data: {"choices":[{"delta":{"content":"hello","tool_calls":[]}}]}
      data: [DONE]
    """.trimIndent()
    val reader = SseReader(raw.byteInputStream())
    assertEquals(StreamUpdate.Delta("hello"),reader.next())
    assertEquals(StreamUpdate.Done,reader.next())
  }

  @Test(expected = AiFailure::class)
  fun refusesCallsWhenToolsNotGranted() {
    val raw = """
      data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"open_app","arguments":"{}"}}]}}]}
      data: [DONE]
    """.trimIndent()
    SseReader(raw.byteInputStream()).next()
  }

  @Test fun incompleteToolStreamCannotCreateProposal() {
    val raw = """
      data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"open_app","arguments":"{}"}}]}}]}
    """.trimIndent()
    val reader = SseReader(raw.byteInputStream(), allowTools = true)
    assertNull(reader.next())
    assertNull(reader.completedToolChoice())
  }

  @Test(expected = AiFailure::class)
  fun rejectsUnknownFunction() {
    val choice = org.json.JSONObject("""{"message":{"tool_calls":[{"type":"function","function":{"name":"unknown","arguments":"{}"}}]}}""")
    DashScopeClient.parsePhoneToolCalls(choice)
  }

  @Test(expected = AiFailure::class)
  fun rejectsInvalidDeviceArguments() {
    val choice = org.json.JSONObject("""{"message":{"tool_calls":[{"type":"function","function":{"name":"remind","arguments":{"minutes":0,"label":"water"}}}]}}""")
    DashScopeClient.parsePhoneToolCalls(choice)
  }

  @Test fun settingsSchemaAdvertisesOnlySupportedKeys() {
    val tools = DashScopeClient.phoneTools()
    val setting = (0 until tools.length()).map { tools.getJSONObject(it).getJSONObject("function") }
      .single { it.getString("name") == "open_settings" }
    val values = setting.getJSONObject("parameters").getJSONObject("properties").getJSONObject("page").getJSONArray("enum")
    assertEquals(AiPolicy.settings.keys.toList(), (0 until values.length()).map { values.getString(it) })
  }

  @Test fun nativeComputerToolParsesGoalAndMultipleAppTargets(){
    val choice=org.json.JSONObject("""{"message":{"tool_calls":[{"type":"function","function":{"name":"computer_use","arguments":{"goal":"Find cats and compare results","apps":["Reader","Maps"],"query":"cats"}}}]}}""")
    assertEquals(listOf(PhoneAction.ComputerUse("Find cats and compare results",listOf("Reader","Maps"),"cats")),
      DashScopeClient.parsePhoneToolCalls(choice))
  }
  @Test fun computerToolIsAdvertisedOnlyWhenEnabled(){
    fun names(enabled:Boolean):Set<String>{
      val tools=DashScopeClient.phoneTools(enabled)
      return (0 until tools.length()).map{tools.getJSONObject(it).getJSONObject("function").getString("name")}.toSet()
    }
    assertTrue("computer_use" in names(true))
    assertFalse("computer_use" in names(false))
    assertTrue("open_app" in names(false))
  }
  @Test fun approvedScopeResolvesActualInstalledAppsWithoutGuessing(){
    val catalog=mapOf("com.example.reader" to "Reader","com.example.maps" to "Maps","com.other.reader" to "Reader")
    assertEquals(listOf("com.example.maps","com.example.reader"),suggestedComputerPackages(catalog,listOf("Maps","com.example.reader")))
    assertTrue(suggestedComputerPackages(catalog,listOf("Reader","unknown")).isEmpty())
  }
  @Test(expected = AiFailure::class)
  fun rejectsComputerToolWithNoAppScope(){
    val choice=org.json.JSONObject("""{"message":{"tool_calls":[{"type":"function","function":{"name":"computer_use","arguments":{"goal":"Find cats","apps":[]}}}]}}""")
    DashScopeClient.parsePhoneToolCalls(choice)
  }

  @Test fun nativeEmailAndClockToolsSupportNaturalGoals(){
    val choice=org.json.JSONObject("""{"message":{"tool_calls":[{"type":"function","function":{"name":"draft_email","arguments":{"to":"recipient@example.com","from":"sender@example.com","subject":"Hello","body":"Draft"}}},{"type":"function","function":{"name":"set_alarm","arguments":{"in_minutes":5}}},{"type":"function","function":{"name":"set_timer","arguments":{"seconds":300}}}]}}""")
    assertEquals(listOf(PhoneAction.DraftEmail("recipient@example.com","Hello","Draft","sender@example.com"),PhoneAction.Alarm(0,0,inMinutes=5),PhoneAction.Timer(300)),DashScopeClient.parsePhoneToolCalls(choice))
  }
  @Test fun invalidArgumentsAreReturnedToModelWithoutLosingOtherCalls(){
    val choice=org.json.JSONObject("""{"message":{"tool_calls":[{"type":"function","function":{"name":"set_alarm","arguments":{"in_minutes":0}}},{"type":"function","function":{"name":"set_timer","arguments":{"seconds":300}}}]}}""")
    val actions=DashScopeClient.parsePhoneToolCalls(choice,recoverInvalid=true)
    assertTrue(actions[0] is PhoneAction.InvalidTool)
    assertTrue((actions[0] as PhoneAction.InvalidTool).reason.contains("in_minutes"))
    assertEquals(PhoneAction.Timer(300),actions[1])
  }
  @Test fun rejectsMixedAlarmTimeModes(){
    val choice=org.json.JSONObject("""{"message":{"tool_calls":[{"type":"function","function":{"name":"set_alarm","arguments":{"in_minutes":5,"hour":9,"minute":0}}}]}}""")
    assertTrue(DashScopeClient.parsePhoneToolCalls(choice,recoverInvalid=true).single() is PhoneAction.InvalidTool)
  }
}
