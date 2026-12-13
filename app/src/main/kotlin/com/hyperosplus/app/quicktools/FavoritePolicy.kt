package com.hyperosplus.app.quicktools

internal object FavoritePolicy {
  const val MAX_FAVORITES = 8

  fun sanitize(ids: List<String>, available: Set<String>): List<String> =
    ids.filter { it in available }.distinct().take(MAX_FAVORITES)

  fun toggle(ids: List<String>, id: String, available: Set<String>): List<String> {
    val current = sanitize(ids, available)
    return when {
      id in current -> current - id
      id !in available || current.size >= MAX_FAVORITES -> current
      else -> current + id
    }
  }

  fun move(ids: List<String>, id: String, delta: Int): List<String> {
    val from = ids.indexOf(id)
    if (from < 0 || delta !in listOf(-1, 1)) return ids
    val to = from + delta
    if (to !in ids.indices) return ids
    return ids.toMutableList().apply {
      removeAt(from)
      add(to, id)
    }
  }
}
