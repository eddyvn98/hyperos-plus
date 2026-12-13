package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class McpPolicyTest{
  private val tool=McpPolicy.tool(JSONObject("""{"name":"lookup","inputSchema":{"type":"object","properties":{"q":{"type":"string","maxLength":12},"count":{"type":"integer","minimum":1,"maximum":5}},"required":["q"],"additionalProperties":false}}"""))
  @Test fun endpoints(){
    assertNotNull(McpPolicy.endpoint("https://example.com/mcp"))
    listOf("http://example.com","https://127.0.0.1/mcp","https://x.local/mcp","https://x.com/mcp?token=secret","https://user@x.com/mcp").forEach{assertNull(McpPolicy.endpoint(it))}
  }
  @Test fun schemaValidation(){
    assertEquals("abc",McpPolicy.arguments(tool,"""{"q":"abc","count":3}""").getString("q"))
    listOf("""{}""","""{"q":"abc","count":2.5}""","""{"q":"abc","count":8}""","""{"q":"abc","extra":true}""").forEach{assertTrue(runCatching{McpPolicy.arguments(tool,it)}.isFailure)}
    assertTrue(runCatching{McpPolicy.arguments(tool.copy(schema="""{"type":"object","oneOf":[]}"""),"{}")}.isFailure)
  }
  @Test fun responseIdentity(){
    assertEquals(7,McpPolicy.reply("""{"jsonrpc":"2.0","id":1,"result":{"value":7}}""",1)?.getInt("value"))
    assertNull(McpPolicy.reply("""{"jsonrpc":"2.0","method":"notifications/progress"}""",1))
    assertTrue(runCatching{McpPolicy.reply("""{"jsonrpc":"2.0","id":2,"result":{}}""",1)}.isFailure)
    assertTrue(runCatching{McpPolicy.reply("""{"jsonrpc":"2.0","id":3,"method":"sampling/createMessage"}""",1)}.isFailure)
  }
  @Test fun modelProposalCannotInventToolOrArguments(){
    assertEquals(tool,McpPolicy.propose("""{"name":"lookup","arguments":{"q":"abc"}}""",listOf(tool)).tool)
    assertTrue(runCatching{McpPolicy.propose("""{"name":"send","arguments":{}}""",listOf(tool))}.isFailure)
    assertTrue(runCatching{McpPolicy.propose("""{"name":"lookup","arguments":{"q":"abc","extra":true}}""",listOf(tool))}.isFailure)
  }
}
