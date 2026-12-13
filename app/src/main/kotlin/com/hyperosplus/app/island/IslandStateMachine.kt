package com.hyperosplus.app.island

enum class IslandMode {
  PREVIEW,
  CHARGING,
  NOTIFICATION,
}

data class IslandState(
  val mode: IslandMode,
  val batteryPercent: Int,
  val notificationAppLabel: String? = null,
) {
  val displayLabel: String
    get() = when (mode) {
      IslandMode.CHARGING -> "Charging"
      IslandMode.PREVIEW -> "HyperIsland"
      IslandMode.NOTIFICATION -> notificationAppLabel ?: "Notification"
    }
  val displayValue: String
    get() = if (mode == IslandMode.NOTIFICATION) "New" else "$batteryPercent%"
}

class IslandStateMachine {
  private var plugged: Boolean? = null

  fun onBatteryChanged(plugged: Boolean, batteryPercent: Int): IslandState? {
    val wasPlugged = this.plugged
    this.plugged = plugged

    return if (wasPlugged == false && plugged) {
      IslandState(IslandMode.CHARGING, batteryPercent.coerceIn(0, 100))
    } else {
      null
    }
  }

  fun preview(batteryPercent: Int): IslandState =
    IslandState(IslandMode.PREVIEW, batteryPercent.coerceIn(0, 100))
}
