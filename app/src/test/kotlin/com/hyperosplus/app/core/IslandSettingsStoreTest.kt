package com.hyperosplus.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class IslandSettingsStoreTest {
  @Test
  fun sanitizeIslandSettings_preservesValidPreferences() {
    val settings = IslandSettings(
      widthDp = 180,
      heightDp = 40,
      verticalOffsetDp = 12,
      position = IslandPosition.BELOW_STATUS_BAR,
      chargingAnimation = false,
    )

    assertEquals(
      settings,
      sanitizeIslandSettings(
        widthDp = 180,
        heightDp = 40,
        verticalOffsetDp = 12,
        position = "BELOW_STATUS_BAR",
        chargingAnimation = false,
      ),
    )
  }

  @Test
  fun sanitizeIslandSettings_preservesMinimumValues() {
    assertEquals(
      IslandSettings(
        widthDp = 120,
        heightDp = 28,
        verticalOffsetDp = 0,
        position = IslandPosition.BELOW_STATUS_BAR,
        chargingAnimation = false,
      ),
      sanitizeIslandSettings(
        widthDp = 120,
        heightDp = 28,
        verticalOffsetDp = 0,
        position = "BELOW_STATUS_BAR",
        chargingAnimation = false,
      ),
    )
  }

  @Test
  fun sanitizeIslandSettings_preservesMaximumValues() {
    assertEquals(
      IslandSettings(widthDp = 260, heightDp = 56, verticalOffsetDp = 32),
      sanitizeIslandSettings(
        widthDp = 260,
        heightDp = 56,
        verticalOffsetDp = 32,
        position = "CAMERA_AREA",
        chargingAnimation = true,
      ),
    )
  }

  @Test
  fun sanitizeIslandSettings_clampsValuesBelowMinimum() {
    assertEquals(
      IslandSettings(
        widthDp = 120,
        heightDp = 28,
        verticalOffsetDp = 0,
        position = IslandPosition.BELOW_STATUS_BAR,
        chargingAnimation = false,
      ),
      sanitizeIslandSettings(
        widthDp = Int.MIN_VALUE,
        heightDp = Int.MIN_VALUE,
        verticalOffsetDp = Int.MIN_VALUE,
        position = "BELOW_STATUS_BAR",
        chargingAnimation = false,
      ),
    )
  }

  @Test
  fun sanitizeIslandSettings_clampsValuesAboveMaximum() {
    assertEquals(
      IslandSettings(widthDp = 260, heightDp = 56, verticalOffsetDp = 32),
      sanitizeIslandSettings(
        widthDp = Int.MAX_VALUE,
        heightDp = Int.MAX_VALUE,
        verticalOffsetDp = Int.MAX_VALUE,
        position = "CAMERA_AREA",
        chargingAnimation = true,
      ),
    )
  }

  @Test
  fun sanitizeIslandSettings_usesDefaultPositionForInvalidValues() {
    assertEquals(
      IslandPosition.CAMERA_AREA,
      sanitizeIslandSettings(160, 32, 4, "REMOVED_POSITION", true).position,
    )
    assertEquals(
      IslandPosition.CAMERA_AREA,
      sanitizeIslandSettings(160, 32, 4, null, true).position,
    )
  }
}
