package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class BrowserAgentTest {
  @Test fun onlyObservedIndices(){
    assertEquals(2,BrowserAgent.choice("{\"index\":2}",3))
    assertEquals(0,BrowserAgent.choice("{\"index\":0}",3))
    assertNull(BrowserAgent.choice("{\"index\":4}",3))
    assertNull(BrowserAgent.choice("{\"index\":1,\"url\":\"https://example.org\"}",3))
    assertNull(BrowserAgent.choice("{\"index\":1} trailing",3))
  }
  @Test fun limitsScopeAndVisitedLinks(){
    val p=BrowserPage("https://example.com/","title","text",listOf(
      "next" to "https://example.com/next","old" to "https://example.com/old","other" to "https://other.example.org/"),false)
    assertEquals(listOf("next" to "https://example.com/next"),BrowserAgent.candidates(p,"example.com",setOf("https://example.com/old")))
  }
  @Test fun checkpointRoundTrip(){
    val p=BrowserPage("https://example.com/","title","text",emptyList(),false)
    val s=BrowserAgent.State(listOf(p),"https://example.com/next")
    assertEquals(s,BrowserAgent.decode(BrowserAgent.encode(s),"example.com"))
  }
}
