package com.hyperosplus.app.island

import com.hyperosplus.app.core.IslandPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayGeometryResolverTest {
  private val resolver = OverlayGeometryResolver()

  @Test
  fun cameraArea_validGeometry_usesRequestedPlacement() {
    val result = resolver.resolve(request())

    assertTrue(result.visible)
    assertEquals(IslandPosition.CAMERA_AREA, result.effectivePosition)
    assertEquals(OverlayFallbackReason.NONE, result.fallbackReason)
    assertEquals(OverlayRect(320, 11, 760, 99), result.bounds)
  }

  @Test
  fun belowStatusBar_validGeometry_staysBelowInset() {
    val result = resolver.resolve(request(requestedPosition = IslandPosition.BELOW_STATUS_BAR))

    assertTrue(result.visible)
    assertEquals(IslandPosition.BELOW_STATUS_BAR, result.effectivePosition)
    assertEquals(OverlayRect(320, 91, 760, 179), result.bounds)
    assertTrue(result.bounds!!.top >= request().statusBarBounds.bottom)
  }

  @Test
  fun landscape_isHiddenWithoutFallback() {
    val result = resolver.resolve(request(orientation = OverlayOrientation.LANDSCAPE))

    assertFalse(result.visible)
    assertNull(result.effectivePosition)
    assertNull(result.bounds)
    assertEquals(OverlayFallbackReason.NOT_PORTRAIT, result.fallbackReason)
  }

  @Test
  fun invalidBaseGeometry_isHidden() {
    val result = resolver.resolve(request(widthPx = 0))

    assertFalse(result.visible)
    assertEquals(OverlayFallbackReason.INVALID_GEOMETRY, result.fallbackReason)
  }

  @Test
  fun oversizedCamera_cutoutLeavesInsufficientContentZone_fallsBack() {
    val result = resolver.resolve(
      request(cutoutBounds = listOf(OverlayRect(400, 0, 680, 80))),
    )

    assertTrue(result.visible)
    assertEquals(IslandPosition.CAMERA_AREA, result.requestedPosition)
    assertEquals(IslandPosition.BELOW_STATUS_BAR, result.effectivePosition)
    assertEquals(OverlayFallbackReason.CAMERA_AREA_UNSAFE, result.fallbackReason)
    assertEquals(OverlayRect(320, 91, 760, 179), result.bounds)
  }

  @Test
  fun partiallyOutsideCutout_fallsBackInsteadOfClipping() {
    val result = resolver.resolve(
      request(cutoutBounds = listOf(OverlayRect(700, 0, 900, 80))),
    )

    assertTrue(result.visible)
    assertEquals(IslandPosition.BELOW_STATUS_BAR, result.effectivePosition)
    assertEquals(OverlayFallbackReason.CAMERA_AREA_UNSAFE, result.fallbackReason)
  }

  @Test
  fun invalidCutout_fallsBack() {
    val result = resolver.resolve(
      request(cutoutBounds = listOf(OverlayRect(520, 0, 520, 80))),
    )

    assertTrue(result.visible)
    assertEquals(IslandPosition.BELOW_STATUS_BAR, result.effectivePosition)
    assertEquals(OverlayFallbackReason.CAMERA_AREA_UNSAFE, result.fallbackReason)
  }

  @Test
  fun belowStatusBar_outOfScreen_isHidden() {
    val result = resolver.resolve(
      request(
        requestedPosition = IslandPosition.BELOW_STATUS_BAR,
        verticalOffsetPx = 2_300,
      ),
    )

    assertFalse(result.visible)
    assertEquals(OverlayFallbackReason.BELOW_STATUS_BAR_UNSAFE, result.fallbackReason)
  }

  @Test
  fun missingCutout_fallsBackBelowStatusBar() {
    val result = resolver.resolve(request(cutoutBounds = emptyList()))

    assertEquals(IslandPosition.BELOW_STATUS_BAR, result.effectivePosition)
  }

  @Test
  fun multipleIntersectingCutouts_fallBack() {
    val result = resolver.resolve(
      request(
        cutoutBounds = listOf(
          OverlayRect(470, 0, 490, 80),
          OverlayRect(580, 0, 600, 80),
        ),
      ),
    )

    assertEquals(IslandPosition.BELOW_STATUS_BAR, result.effectivePosition)
  }

  @Test
  fun fallbackIntersectingCutout_isHidden() {
    val result = resolver.resolve(
      request(
        requestedPosition = IslandPosition.BELOW_STATUS_BAR,
        cutoutBounds = listOf(OverlayRect(513, 0, 567, 200)),
      ),
    )

    assertFalse(result.visible)
  }

  private fun request(
    requestedPosition: IslandPosition = IslandPosition.CAMERA_AREA,
    orientation: OverlayOrientation = OverlayOrientation.PORTRAIT,
    cutoutBounds: List<OverlayRect> = listOf(OverlayRect(513, 0, 567, 80)),
    widthPx: Int = 440,
    verticalOffsetPx: Int = 11,
  ) = OverlayGeometryRequest(
    requestedPosition = requestedPosition,
    orientation = orientation,
    screenBounds = OverlayRect(0, 0, 1080, 2400),
    statusBarBounds = OverlayRect(0, 0, 1080, 80),
    cutoutBounds = cutoutBounds,
    availableBounds = OverlayRect(0, 0, 1080, 2400),
    widthPx = widthPx,
    heightPx = 88,
    verticalOffsetPx = verticalOffsetPx,
  )
}
