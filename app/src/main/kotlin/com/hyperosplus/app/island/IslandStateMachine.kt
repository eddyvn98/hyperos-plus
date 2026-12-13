package com.hyperosplus.app.island

enum class IslandMode {
  PREVIEW,
  CHARGING,
}

data class IslandState(
  val mode: IslandMode,
  val batteryPercent: Int,
)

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
