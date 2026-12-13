package com.hyperosplus.app.ai

import org.junit.Assert.*
import org.junit.Test

class AgentWebHistoryTest {
  @Test fun codecRoundTripAndOrdering() {
    val old = AgentWebConversation(id = "old", title = "Work", titleLocked = true,
      pinned = false, updatedAt = 10, draft = "draft",
      turns = listOf(ChatTurn("Question", "**Answer**")), activeUser = "Next", activeAnswer = "Partial")
    val pinned = old.copy(id = "pinned", pinned = true, updatedAt = 1)
    val decoded = AgentWebHistoryCodec.decode(AgentWebHistoryCodec.encode(listOf(old, pinned)))
    assertEquals(listOf("pinned", "old"), decoded.map { it.id })
    assertEquals("draft", decoded[1].draft)
    assertEquals("Next", decoded[1].activeUser)
    assertEquals("Partial", decoded[1].activeAnswer)
    assertTrue(decoded[1].titleLocked)
    assertEquals("**Answer**", decoded[1].turns.single().assistant)
  }

  @Test fun codecBoundsConversationsTurnsAndDuplicateIds() {
    val turns = (1..25).map { ChatTurn("u$it", "a$it") }
    val items = (1..60).map { AgentWebConversation(id = "id$it", turns = turns) } +
      AgentWebConversation(id = "id1", title = "duplicate")
    val decoded = AgentWebHistoryCodec.decode(AgentWebHistoryCodec.encode(items))
    assertEquals(AGENTWEB_MAX_CONVERSATIONS, decoded.size)
    assertEquals(1, decoded.count { it.id == "id1" })
    assertEquals(AGENTWEB_MAX_TURNS, decoded.first().turns.size)
    assertEquals("u6", decoded.first().turns.first().user)
    assertEquals("u25", decoded.first().turns.last().user)
  }

  @Test fun codecRejectsUnknownVersion() {
    assertThrows(IllegalArgumentException::class.java) {
      AgentWebHistoryCodec.decode("{\"version\":99,\"items\":[]}")
    }
  }

  @Test fun skillRegistryCoversUniqueModes() {
    assertEquals(AgentSkill.entries.size, AgentSkill.entries.map { it.id }.toSet().size)
    assertEquals(AgentSkill.entries.size, AgentSkill.entries.map { it.modeName }.toSet().size)
    AgentSkill.entries.forEach { assertSame(it, AgentSkill.forMode(it.modeName)) }
    assertNull(AgentSkill.forMode("CHAT"))
  }
}
