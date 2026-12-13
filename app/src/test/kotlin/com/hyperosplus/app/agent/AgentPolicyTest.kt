package com.hyperosplus.app.agent

import org.junit.Assert.*
import org.junit.Test

class AgentPolicyTest {
  @Test fun onlySearchControlsAllowed() {
    val controls = listOf(Control(0, SearchControl.OPEN_SEARCH), Control(1, SearchControl.SEARCH_INPUT))
    assertTrue(AgentPolicy.permits(Decision(SearchAction.CLICK, 0), controls, false, false))
    assertFalse(AgentPolicy.permits(Decision(SearchAction.CLICK, 1), controls, false, false))
    assertFalse(AgentPolicy.permits(Decision(SearchAction.SUBMIT, 1), controls, false, false))
    assertTrue(AgentPolicy.permits(Decision(SearchAction.TYPE_QUERY, 1), controls, false, false))
    assertTrue(AgentPolicy.permits(Decision(SearchAction.SUBMIT, 1), controls, true, false))
  }
  @Test fun resultRequiresObservedResultsAndSubmission() {
    val controls = listOf(Control(0, SearchControl.RESULTS))
    assertFalse(AgentPolicy.permits(Decision(SearchAction.DONE), controls, true, false))
    assertFalse(AgentPolicy.permits(Decision(SearchAction.DONE), emptyList(), true, true))
    assertFalse(AgentPolicy.permits(Decision(SearchAction.DONE), controls, true, true))
    assertTrue(AgentPolicy.permits(Decision(SearchAction.DONE), controls, true, true, queryMatches = true))
  }
  @Test fun modelCannotSupplyTextOrCoordinates() {
    assertEquals(Decision(SearchAction.TYPE_QUERY, 1), AgentPolicy.parse("""{"action":"TYPE_QUERY","id":1}"""))
    listOf("""{"action":"TYPE_QUERY","id":1,"text":"injected"}""",
      """{"action":"CLICK","x":20,"y":50}""", """{"action":"CLICK","id":-1}""",
      """{"action":"CLICK","id":"1"}""", """{"action":"DONE","id":1}""").forEach { assertNull(AgentPolicy.parse(it)) }
  }
  @Test fun queriesAreBounded() {
    assertTrue(AgentPolicy.validQuery("Revit cơ bản"))
    assertFalse(AgentPolicy.validQuery("x".repeat(161)))
    assertFalse(AgentPolicy.validQuery("a\nb"))
  }
}
