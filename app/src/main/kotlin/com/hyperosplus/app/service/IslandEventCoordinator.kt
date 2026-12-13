package com.hyperosplus.app.service

enum class IslandServiceMode {
  STOPPED,
  PREVIEW_ONLY,
  RUNNING,
}

data class IslandEventTicket(
  val generation: Long,
  val createdAtMs: Long,
  val stopServiceOnCompletion: Boolean,
)

class IslandEventCoordinator(
  private val eventValidityMs: Long = 5_000L,
) {
  var mode: IslandServiceMode = IslandServiceMode.STOPPED
    private set

  private var generation = 0L

  fun startRunning() {
    generation++
    mode = IslandServiceMode.RUNNING
  }

  fun beginPreview(nowMs: Long): IslandEventTicket {
    val temporary = mode != IslandServiceMode.RUNNING
    mode = if (temporary) IslandServiceMode.PREVIEW_ONLY else IslandServiceMode.RUNNING
    return newTicket(nowMs, temporary)
  }

  fun beginRunningEvent(nowMs: Long): IslandEventTicket? {
    if (mode != IslandServiceMode.RUNNING) return null
    return newTicket(nowMs, stopServiceOnCompletion = false)
  }

  fun isValid(ticket: IslandEventTicket, nowMs: Long): Boolean {
    val ageMs = nowMs - ticket.createdAtMs
    return ticket.generation == generation &&
      mode != IslandServiceMode.STOPPED &&
      ageMs >= 0L &&
      ageMs <= eventValidityMs
  }

  fun complete(ticket: IslandEventTicket): Boolean {
    if (ticket.generation != generation || mode == IslandServiceMode.STOPPED) return false
    generation++
    if (ticket.stopServiceOnCompletion && mode == IslandServiceMode.PREVIEW_ONLY) {
      mode = IslandServiceMode.STOPPED
      return true
    }
    return false
  }

  fun invalidateTransientEvent(): Boolean {
    generation++
    if (mode == IslandServiceMode.PREVIEW_ONLY) {
      mode = IslandServiceMode.STOPPED
      return true
    }
    return false
  }

  fun stop() {
    generation++
    mode = IslandServiceMode.STOPPED
  }

  private fun newTicket(nowMs: Long, stopServiceOnCompletion: Boolean): IslandEventTicket {
    generation++
    return IslandEventTicket(generation, nowMs, stopServiceOnCompletion)
  }
}
