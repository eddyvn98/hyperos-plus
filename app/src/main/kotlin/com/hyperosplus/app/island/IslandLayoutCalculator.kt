package com.hyperosplus.app.island

data class IslandRectF(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
) {
  val width: Float get() = right - left
  val height: Float get() = bottom - top
  val centerY: Float get() = (top + bottom) / 2f

  fun intersects(other: IslandRectF): Boolean =
    left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

data class IslandDimensionsDp(
  val widthDp: Int,
  val heightDp: Int,
)

data class IslandLayoutInput(
  val measuredWidthPx: Int,
  val measuredHeightPx: Int,
  val cameraGap: IslandRectF? = null,
  val density: Float,
  val scaledDensity: Float,
  val fontScale: Float,
  val labelWidthAtDensityPx: Float,
  val percentWidthAtDensityPx: Float,
)

data class IslandIconRegion(
  val centerX: Float,
  val centerY: Float,
  val radiusPx: Float,
  val collisionRadiusPx: Float,
)

data class IslandTextRegion(
  val left: Float,
  val top: Float,
  val right: Float,
  val bottom: Float,
  val maxWidthPx: Float,
  val textSizePx: Float,
) {
  val centerY: Float get() = (top + bottom) / 2f
  val bounds: IslandRectF get() = IslandRectF(left, top, right, bottom)
}

data class IslandLayout(
  val capsuleBounds: IslandRectF,
  val icon: IslandIconRegion?,
  val label: IslandTextRegion?,
  val percent: IslandTextRegion?,
)

class IslandLayoutCalculator {
  fun calculate(input: IslandLayoutInput): IslandLayout? {
    if (
      input.measuredWidthPx <= 0 || input.measuredHeightPx <= 0 ||
      input.density <= 0f || input.scaledDensity <= 0f || input.fontScale <= 0f ||
      input.labelWidthAtDensityPx < 0f || input.percentWidthAtDensityPx <= 0f
    ) {
      return null
    }

    val density = input.density
    val inset = minOf(density, input.measuredWidthPx / 8f, input.measuredHeightPx / 8f)
    val capsule = IslandRectF(
      left = inset,
      top = inset,
      right = input.measuredWidthPx - inset,
      bottom = input.measuredHeightPx - inset,
    )
    if (capsule.width <= 0f || capsule.height <= 0f) return null

    val textDensity = maxOf(input.scaledDensity, input.density * input.fontScale)
    val percentBaseSize = PERCENT_TEXT_SIZE_SP * textDensity
    val labelBaseSize = LABEL_TEXT_SIZE_SP * textDensity
    val percentVerticalScale = (capsule.height * 0.52f / percentBaseSize).coerceAtMost(1f)
    val labelVerticalScale = (capsule.height * 0.48f / labelBaseSize).coerceAtMost(1f)
    val percentBaseWidth = input.percentWidthAtDensityPx * textDensity / density
    val labelBaseWidth = input.labelWidthAtDensityPx * textDensity / density
    val padding = minOf(12f * density, capsule.height * 0.24f, capsule.width / 4f)
    val spacing = minOf(8f * density, capsule.height * 0.2f)
    val iconRadius = minOf(capsule.height * 0.17f, 12f * density)
    val iconCollisionRadius = iconRadius + 2f * density
    val iconReservation = iconCollisionRadius * 2f

    val safeCameraGap = input.cameraGap
      ?.takeIf { it.width > 0f && it.height > 0f && capsule.intersects(it) }
      ?.let {
        IslandRectF(
          left = (it.left - CAMERA_CLEARANCE_DP * density).coerceAtLeast(capsule.left),
          top = it.top,
          right = (it.right + CAMERA_CLEARANCE_DP * density).coerceAtMost(capsule.right),
          bottom = it.bottom,
        )
      }

    return if (safeCameraGap == null) {
      calculateWithoutCamera(
        capsule = capsule,
        padding = padding,
        spacing = spacing,
        iconRadius = iconRadius,
        iconCollisionRadius = iconCollisionRadius,
        iconReservation = iconReservation,
        percentBaseWidth = percentBaseWidth,
        percentBaseSize = percentBaseSize,
        percentVerticalScale = percentVerticalScale,
        labelBaseWidth = labelBaseWidth,
        labelBaseSize = labelBaseSize,
        labelVerticalScale = labelVerticalScale,
        density = density,
      )
    } else {
      calculateWithCamera(
        capsule = capsule,
        cameraGap = safeCameraGap,
        padding = padding,
        spacing = spacing,
        iconRadius = iconRadius,
        iconCollisionRadius = iconCollisionRadius,
        iconReservation = iconReservation,
        percentBaseWidth = percentBaseWidth,
        percentBaseSize = percentBaseSize,
        percentVerticalScale = percentVerticalScale,
        labelBaseWidth = labelBaseWidth,
        labelBaseSize = labelBaseSize,
        labelVerticalScale = labelVerticalScale,
        density = density,
      )
    }
  }

  private fun calculateWithoutCamera(
    capsule: IslandRectF,
    padding: Float,
    spacing: Float,
    iconRadius: Float,
    iconCollisionRadius: Float,
    iconReservation: Float,
    percentBaseWidth: Float,
    percentBaseSize: Float,
    percentVerticalScale: Float,
    labelBaseWidth: Float,
    labelBaseSize: Float,
    labelVerticalScale: Float,
    density: Float,
  ): IslandLayout {
    val left = capsule.left + padding
    val right = capsule.right - padding
    val totalWidth = (right - left).coerceAtLeast(0f)
    val verticallySizedPercentWidth = percentBaseWidth * percentVerticalScale
    val showIcon = totalWidth >= verticallySizedPercentWidth + iconReservation + spacing
    val icon = if (showIcon) {
      IslandIconRegion(
        centerX = left + iconCollisionRadius,
        centerY = capsule.centerY,
        radiusPx = iconRadius,
        collisionRadiusPx = iconCollisionRadius,
      )
    } else {
      null
    }
    val contentAfterIcon = if (showIcon) left + iconReservation + spacing else left
    val availablePercentWidth = (right - contentAfterIcon).coerceAtLeast(0f)
    val percentScale = minOf(percentVerticalScale, availablePercentWidth / percentBaseWidth)
      .coerceIn(0f, 1f)
    val percentWidth = percentBaseWidth * percentScale
    val percent = IslandTextRegion(
      left = right - percentWidth,
      top = capsule.top,
      right = right,
      bottom = capsule.bottom,
      maxWidthPx = percentWidth,
      textSizePx = percentBaseSize * percentScale,
    )
    val labelWidth = (percent.left - spacing - contentAfterIcon).coerceAtLeast(0f)
    val label = labelRegion(
      left = contentAfterIcon,
      right = contentAfterIcon + labelWidth,
      capsule = capsule,
      labelBaseWidth = labelBaseWidth * labelVerticalScale,
      labelTextSize = labelBaseSize * labelVerticalScale,
      density = density,
    )
    return IslandLayout(capsule, icon, label, percent)
  }

  private fun calculateWithCamera(
    capsule: IslandRectF,
    cameraGap: IslandRectF,
    padding: Float,
    spacing: Float,
    iconRadius: Float,
    iconCollisionRadius: Float,
    iconReservation: Float,
    percentBaseWidth: Float,
    percentBaseSize: Float,
    percentVerticalScale: Float,
    labelBaseWidth: Float,
    labelBaseSize: Float,
    labelVerticalScale: Float,
    density: Float,
  ): IslandLayout {
    val segments = listOfNotNull(
      Segment(capsule.left, cameraGap.left, isRight = false).takeIf { it.width > 0f },
      Segment(cameraGap.right, capsule.right, isRight = true).takeIf { it.width > 0f },
    )
    if (segments.isEmpty()) return IslandLayout(capsule, null, null, null)

    val percentSegment = segments.maxWithOrNull(
      compareBy<Segment> { it.innerWidth(padding) }.thenBy { it.isRight },
    )!!
    val percentPadding = percentSegment.padding(padding)
    val percentAvailable = percentSegment.innerWidth(padding).coerceAtLeast(0f)
    val percentScale = minOf(percentVerticalScale, percentAvailable / percentBaseWidth).coerceIn(0f, 1f)
    val percentWidth = percentBaseWidth * percentScale
    val percentRight = if (percentSegment.isRight) {
      percentSegment.right - percentPadding
    } else {
      percentSegment.left + percentPadding + percentWidth
    }
    val percent = IslandTextRegion(
      left = percentRight - percentWidth,
      top = capsule.top,
      right = percentRight,
      bottom = capsule.bottom,
      maxWidthPx = percentWidth,
      textSizePx = percentBaseSize * percentScale,
    )

    val otherSegment = segments.firstOrNull { it !== percentSegment }
    val icon = otherSegment?.takeIf { it.innerWidth(padding) >= iconReservation }?.let { segment ->
      val segmentPadding = segment.padding(padding)
      IslandIconRegion(
        centerX = if (segment.isRight) {
          segment.right - segmentPadding - iconCollisionRadius
        } else {
          segment.left + segmentPadding + iconCollisionRadius
        },
        centerY = capsule.centerY,
        radiusPx = iconRadius,
        collisionRadiusPx = iconCollisionRadius,
      )
    }

    val otherLabelSlot = otherSegment?.let { segment ->
      val segmentPadding = segment.padding(padding)
      when {
        icon == null -> segment.left + segmentPadding to segment.right - segmentPadding
        segment.isRight -> segment.left + segmentPadding to icon.centerX - iconCollisionRadius - spacing
        else -> icon.centerX + iconCollisionRadius + spacing to segment.right - segmentPadding
      }
    }
    val percentLabelSlot = if (percentSegment.isRight) {
      percentSegment.left + percentPadding to percent.left - spacing
    } else {
      percent.right + spacing to percentSegment.right - percentPadding
    }
    val labelSlot = listOfNotNull(otherLabelSlot, percentLabelSlot)
      .maxByOrNull { (left, right) -> right - left }
    val label = labelSlot?.let { (left, right) ->
      labelRegion(
        left = left,
        right = right,
        capsule = capsule,
        labelBaseWidth = labelBaseWidth * labelVerticalScale,
        labelTextSize = labelBaseSize * labelVerticalScale,
        density = density,
      )
    }
    return IslandLayout(capsule, icon, label, percent)
  }

  private fun labelRegion(
    left: Float,
    right: Float,
    capsule: IslandRectF,
    labelBaseWidth: Float,
    labelTextSize: Float,
    density: Float,
  ): IslandTextRegion? {
    val available = (right - left).coerceAtLeast(0f)
    val minimumUsefulWidth = minOf(MIN_LABEL_WIDTH_DP * density, labelBaseWidth)
    if (labelBaseWidth <= 0f || available < minimumUsefulWidth || available <= 0f) return null
    return IslandTextRegion(
      left = left,
      top = capsule.top,
      right = right,
      bottom = capsule.bottom,
      maxWidthPx = available,
      textSizePx = labelTextSize,
    )
  }

  private data class Segment(
    val left: Float,
    val right: Float,
    val isRight: Boolean,
  ) {
    val width: Float get() = right - left

    fun padding(maximum: Float): Float = minOf(maximum, width / 4f)

    fun innerWidth(maximum: Float): Float = (width - 2f * padding(maximum)).coerceAtLeast(0f)
  }

  companion object {
    const val MIN_WIDTH_DP = 120
    const val MAX_WIDTH_DP = 260
    const val MIN_HEIGHT_DP = 28
    const val MAX_HEIGHT_DP = 56

    private const val PERCENT_TEXT_SIZE_SP = 13f
    private const val LABEL_TEXT_SIZE_SP = 12f
    private const val CAMERA_CLEARANCE_DP = 6f
    private const val MIN_LABEL_WIDTH_DP = 16f

    fun coerceDimensionsDp(widthDp: Int, heightDp: Int): IslandDimensionsDp = IslandDimensionsDp(
      widthDp = widthDp.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP),
      heightDp = heightDp.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP),
    )
  }
}
