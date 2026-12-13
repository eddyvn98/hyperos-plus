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
    val p=BrowserPage("https://example.com/","title","text",listOf("next" to "https://example.com/next"),false)
    val s=BrowserAgent.State(listOf(p),"https://example.com/next")
    assertEquals(s,BrowserAgent.decode(BrowserAgent.encode(s),"example.com"))
  }
  @Test fun resumesPendingDecisionWithoutRefetching()=kotlinx.coroutines.runBlocking{
    val first="https://example.com/"
    val second="https://example.com/next"
    val query=BrowserQuery(first,"summarize")
    var saved=""
    val fetched=mutableListOf<String>()
    val page=BrowserPage(first,"first","text",listOf("next" to second),false)
    val interrupted=runCatching{
      BrowserAgent.traverse(query,"",{saved=it},{_,_->},
        {url->fetched.add(url);page},{_,_->throw IllegalStateException("synthetic kill")})
    }
    assertTrue(interrupted.isFailure)
    assertTrue(BrowserAgent.decode(saved,"example.com").awaitingChoice)
    val result=BrowserAgent.traverse(query,saved,{saved=it},{_,_->},
      {url->fetched.add(url);BrowserPage(url,"second","more",emptyList(),false)},{_,_->1})
    assertEquals(listOf(first,second),fetched)
    assertEquals(listOf(first,second),result.pages.map{it.url})
    assertFalse(result.awaitingChoice)
    assertNull(result.next)
  }
  @Test(expected=IllegalArgumentException::class) fun rejectsUnobservedResumeUrl(){
    val p=BrowserPage("https://example.com/","title","text",emptyList(),false)
    BrowserAgent.decode(BrowserAgent.encode(BrowserAgent.State(listOf(p),"https://example.com/unobserved")),"example.com")
  }
}
