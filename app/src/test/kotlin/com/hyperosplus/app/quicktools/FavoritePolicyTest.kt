package com.hyperosplus.app.quicktools

import org.junit.Assert.*
import org.junit.Test

class FavoritePolicyTest {
  private val available = ('a'..'j').map(Char::toString).toSet()

  @Test fun sanitizesMissingDuplicateAndOverLimit() {
    assertEquals(listOf("a", "b", "c", "d", "e", "f", "g", "h"),
      FavoritePolicy.sanitize(listOf("z", "a", "a", "b", "c", "d", "e", "f", "g", "h", "i"), available))
  }

  @Test fun toggleAddsAndRemoves() {
    assertEquals(listOf("a", "b"), FavoritePolicy.toggle(listOf("a"), "b", available))
    assertEquals(listOf("b"), FavoritePolicy.toggle(listOf("a", "b"), "a", available))
  }

  @Test fun toggleRejectsUnknownAndFull() {
    val full = ('a'..'h').map(Char::toString)
    assertEquals(full, FavoritePolicy.toggle(full, "i", available))
    assertEquals(listOf("a"), FavoritePolicy.toggle(listOf("a"), "z", available))
  }

  @Test fun reorderIsBoundedAndPreservesOthers() {
    assertEquals(listOf("b", "a", "c"), FavoritePolicy.move(listOf("a", "b", "c"), "b", -1))
    assertEquals(listOf("a", "c", "b"), FavoritePolicy.move(listOf("a", "b", "c"), "b", 1))
    assertEquals(listOf("a", "b"), FavoritePolicy.move(listOf("a", "b"), "a", -1))
    assertEquals(listOf("a", "b"), FavoritePolicy.move(listOf("a", "b"), "z", 1))
  }
}
