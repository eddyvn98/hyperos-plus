package com.hyperosplus.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IslandStateMachineTest {
  @Test
  fun firstBatteryBroadcast_onlyRecordsBaseline() {
    val machine = IslandStateMachine()

    assertNull(machine.onBatteryChanged(plugged = true, batteryPercent = 60))
  }

  @Test
  fun unpluggedToPlugged_returnsChargingState() {
    val machine = IslandStateMachine()
    machine.onBatteryChanged(plugged = false, batteryPercent = 59)

    val state = machine.onBatteryChanged(plugged = true, batteryPercent = 60)

    assertEquals(IslandState(IslandMode.CHARGING, 60), state)
  }

  @Test
  fun repeatedBroadcastWhilePlugged_doesNotShowAgain() {
    val machine = IslandStateMachine()
    machine.onBatteryChanged(plugged = false, batteryPercent = 59)
    machine.onBatteryChanged(plugged = true, batteryPercent = 60)

    assertNull(machine.onBatteryChanged(plugged = true, batteryPercent = 61))
  }

  @Test
  fun unplugged_updatesStateSoNextPlugInShowsAgain() {
    val machine = IslandStateMachine()
    machine.onBatteryChanged(plugged = false, batteryPercent = 50)
    machine.onBatteryChanged(plugged = true, batteryPercent = 60)
    machine.onBatteryChanged(plugged = true, batteryPercent = 70)

    assertNull(machine.onBatteryChanged(plugged = false, batteryPercent = 75))
    assertEquals(
      IslandState(IslandMode.CHARGING, 76),
      machine.onBatteryChanged(plugged = true, batteryPercent = 76),
    )
  }

  @Test
  fun chargingState_coercesBatteryPercentToValidRange() {
    val machine = IslandStateMachine()
    machine.onBatteryChanged(plugged = false, batteryPercent = 0)
    assertEquals(
      IslandState(IslandMode.CHARGING, 0),
      machine.onBatteryChanged(plugged = true, batteryPercent = -10),
    )

    machine.onBatteryChanged(plugged = false, batteryPercent = 100)
    assertEquals(
      IslandState(IslandMode.CHARGING, 100),
      machine.onBatteryChanged(plugged = true, batteryPercent = 110),
    )
  }

  @Test
  fun preview_alwaysReturnsPreviewWithCoercedPercent() {
    val machine = IslandStateMachine()

    assertEquals(IslandState(IslandMode.PREVIEW, 0), machine.preview(-10))
    assertEquals(IslandState(IslandMode.PREVIEW, 50), machine.preview(50))
    assertEquals(IslandState(IslandMode.PREVIEW, 100), machine.preview(110))
  }
}
