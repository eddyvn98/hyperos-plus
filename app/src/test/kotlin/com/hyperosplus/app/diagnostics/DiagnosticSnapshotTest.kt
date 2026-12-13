package com.hyperosplus.app.diagnostics

import org.junit.Assert.*
import org.junit.Test

class DiagnosticSnapshotTest {
  private val snapshot = DiagnosticSnapshot(
    "0.1.0-rc01", 33, "RUNNING", true, true, false, false,
    2, false, false, false, true, false, false, true,
    "CAMERA_AREA", 160, 32, 4,
  )

  @Test fun reportContainsOnlyExpectedFields() {
    val lines = snapshot.toReport().lines()
    assertEquals("HyperOS Plus diagnostics", lines.first())
    assertEquals(
      setOf("version", "androidApi", "serviceMode", "overlayAllowed", "notificationsAllowed",
        "listenerAccess", "listenerConnected", "selectedAppCount", "mediaEnabled",
        "processRecovery", "bootRecovery", "recoveryArmed", "backgroundRestricted",
        "batteryExempt", "animationsEnabled", "placement", "widthDp", "heightDp", "offsetDp"),
      lines.drop(1).map { it.substringBefore("=") }.toSet(),
    )
    assertTrue("selectedAppCount=2" in lines)
    assertTrue("version=0.1.0-rc01" in lines)
  }

  @Test fun unknownModesAndPlacementsAreNotEmitted() {
    val report = snapshot.copy(serviceMode = "unknown\nprivate", placement = "unexpected").toReport()
    assertTrue("serviceMode=UNKNOWN" in report)
    assertTrue("placement=UNKNOWN" in report)
    assertFalse("private" in report)
  }
}
