package com.hyperosplus.app.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandLayoutCalculatorTest {
  private val calculator = IslandLayoutCalculator()

  @Test
  fun defaultLayout_keepsAllContentInsideCapsule() {
    val layout = calculator.calculate(input())!!

    assertInside(layout.capsuleBounds, layout.percent!!.bounds)
    layout.label?.let { assertInside(layout.capsuleBounds, it.bounds) }
    assertNotNull(layout.icon)
  }

  @Test
  fun battery100AndLargeFont_percentRemainsVisibleWithoutClipping() {
    val layout = calculator.calculate(
      input(
        fontScale = 1.5f,
        scaledDensity = 1.5f * DENSITY,
        percentWidthAtDensityPx = 105f,
      ),
    )!!

    val percent = layout.percent!!
    assertInside(layout.capsuleBounds, percent.bounds)
    assertTrue(percent.maxWidthPx > 0f)
    assertTrue(percent.textSizePx > 0f)
  }

  @Test
  fun minimumWidthAndMaximumFont_prioritizePercentOverLabelAndIcon() {
    val layout = calculator.calculate(
      input(
        measuredWidthPx = 330,
        measuredHeightPx = 77,
        fontScale = 2f,
        scaledDensity = 2f * DENSITY,
        percentWidthAtDensityPx = 110f,
      ),
    )!!

    val percent = layout.percent!!
    assertInside(layout.capsuleBounds, percent.bounds)
    layout.label?.let { label ->
      assertTrue(label.right <= percent.left || label.left >= percent.right)
    }
  }

  @Test
  fun cameraGap_textAndIconNeverEnterReservedArea() {
    val gap = IslandRectF(193f, 0f, 247f, 80f)
    val layout = calculator.calculate(input(cameraGap = gap))!!

    assertClearOfCamera(layout.percent!!.bounds, gap)
    layout.label?.let { assertClearOfCamera(it.bounds, gap) }
    layout.icon?.let { icon ->
      assertTrue(
        icon.centerX + icon.collisionRadiusPx <= gap.left ||
          icon.centerX - icon.collisionRadiusPx >= gap.right,
      )
    }
  }

  @Test
  fun collapsedCameraLayout_hidesIconAndKeepsPercent() {
    val gap = IslandRectF(50f, 0f, 104f, 80f)
    val layout = calculator.calculate(
      input(measuredWidthPx = 154, cameraGap = gap),
    )!!

    assertNull(layout.icon)
    val percent = layout.percent!!
    assertClearOfCamera(percent.bounds, gap)
  }

  @Test
  fun dimensionsAreClampedToSupportedRange() {
    assertEquals(
      IslandDimensionsDp(120, 28),
      IslandLayoutCalculator.coerceDimensionsDp(Int.MIN_VALUE, Int.MIN_VALUE),
    )
    assertEquals(
      IslandDimensionsDp(260, 56),
      IslandLayoutCalculator.coerceDimensionsDp(Int.MAX_VALUE, Int.MAX_VALUE),
    )
  }

  @Test
  fun invalidMeasurements_returnNoLayout() {
    assertNull(calculator.calculate(input(measuredWidthPx = 0)))
    assertNull(calculator.calculate(input(density = 0f)))
    assertNull(calculator.calculate(input(percentWidthAtDensityPx = 0f)))
  }

  private fun input(
    measuredWidthPx: Int = 440,
    measuredHeightPx: Int = 88,
    cameraGap: IslandRectF? = null,
    density: Float = DENSITY,
    scaledDensity: Float = DENSITY,
    fontScale: Float = 1f,
    percentWidthAtDensityPx: Float = 90f,
  ) = IslandLayoutInput(
    measuredWidthPx = measuredWidthPx,
    measuredHeightPx = measuredHeightPx,
    cameraGap = cameraGap,
    density = density,
    scaledDensity = scaledDensity,
    fontScale = fontScale,
    labelWidthAtDensityPx = 180f,
    percentWidthAtDensityPx = percentWidthAtDensityPx,
  )

  private fun assertInside(container: IslandRectF, content: IslandRectF) {
    assertTrue(content.left >= container.left)
    assertTrue(content.top >= container.top)
    assertTrue(content.right <= container.right)
    assertTrue(content.bottom <= container.bottom)
  }

  private fun assertClearOfCamera(content: IslandRectF, cameraGap: IslandRectF) {
    assertTrue(content.right <= cameraGap.left || content.left >= cameraGap.right)
  }

  private companion object {
    const val DENSITY = 2.75f
  }
}
