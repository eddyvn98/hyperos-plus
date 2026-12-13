package com.hyperosplus.app.island

import com.hyperosplus.app.core.IslandPosition

enum class OverlayOrientation {
  PORTRAIT,
  LANDSCAPE,
  UNDEFINED,
}

enum class OverlayFallbackReason {
  NONE,
  NOT_PORTRAIT,
  INVALID_GEOMETRY,
  CAMERA_AREA_UNSAFE,
  CAMERA_ATTACHMENT_FAILED,
  BELOW_STATUS_BAR_UNSAFE,
}

data class OverlayRect(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
) {
  val width: Int get() = right - left
  val height: Int get() = bottom - top

  fun isWellFormed(): Boolean = left <= right && top <= bottom

  fun isEmpty(): Boolean = width <= 0 || height <= 0

  fun contains(other: OverlayRect): Boolean =
    left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

  fun intersects(other: OverlayRect): Boolean =
    left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

data class OverlayGeometryRequest(
  val requestedPosition: IslandPosition,
  val orientation: OverlayOrientation,
  val screenBounds: OverlayRect,
  val statusBarBounds: OverlayRect,
  val cutoutBounds: List<OverlayRect>,
  val availableBounds: OverlayRect,
  val widthPx: Int,
  val heightPx: Int,
  val verticalOffsetPx: Int,
)

data class OverlayGeometryResult(
  val requestedPosition: IslandPosition,
  val effectivePosition: IslandPosition?,
  val visible: Boolean,
  val bounds: OverlayRect?,
  val fallbackReason: OverlayFallbackReason,
)

class OverlayGeometryResolver {
  fun resolve(request: OverlayGeometryRequest): OverlayGeometryResult {
    if (request.orientation != OverlayOrientation.PORTRAIT) {
      return hidden(request, OverlayFallbackReason.NOT_PORTRAIT)
    }
    if (!hasValidBaseGeometry(request)) {
      return hidden(request, OverlayFallbackReason.INVALID_GEOMETRY)
    }

    return when (request.requestedPosition) {
      IslandPosition.CAMERA_AREA -> resolveCameraArea(request)
      IslandPosition.BELOW_STATUS_BAR -> {
        val below = belowStatusBarBounds(request)
        if (below != null) {
          visible(request, IslandPosition.BELOW_STATUS_BAR, below)
        } else {
          hidden(request, OverlayFallbackReason.BELOW_STATUS_BAR_UNSAFE)
        }
      }
    }
  }

  private fun resolveCameraArea(request: OverlayGeometryRequest): OverlayGeometryResult {
    val left = request.screenBounds.left + (request.screenBounds.width - request.widthPx) / 2
    val top = request.screenBounds.top + request.verticalOffsetPx
    val candidate = OverlayRect(
      left = left,
      top = top,
      right = left + request.widthPx,
      bottom = top + request.heightPx,
    )
    if (request.screenBounds.contains(candidate) && isCameraContentSafe(candidate, request.cutoutBounds)) {
      return visible(request, IslandPosition.CAMERA_AREA, candidate)
    }

    val fallback = belowStatusBarBounds(request)
    return if (fallback != null) {
      OverlayGeometryResult(
        requestedPosition = request.requestedPosition,
        effectivePosition = IslandPosition.BELOW_STATUS_BAR,
        visible = true,
        bounds = fallback,
        fallbackReason = OverlayFallbackReason.CAMERA_AREA_UNSAFE,
      )
    } else {
      hidden(request, OverlayFallbackReason.CAMERA_AREA_UNSAFE)
    }
  }

  private fun hasValidBaseGeometry(request: OverlayGeometryRequest): Boolean =
    request.screenBounds.isWellFormed() &&
      !request.screenBounds.isEmpty() &&
      request.availableBounds.isWellFormed() &&
      !request.availableBounds.isEmpty() &&
      request.screenBounds.contains(request.availableBounds) &&
      request.statusBarBounds.isWellFormed() &&
      request.screenBounds.contains(request.statusBarBounds) &&
      request.statusBarBounds.bottom <= request.availableBounds.bottom &&
      request.widthPx > 0 &&
      request.heightPx > 0 &&
      request.verticalOffsetPx >= 0

  private fun isCameraContentSafe(candidate: OverlayRect, cutouts: List<OverlayRect>): Boolean {
    if (cutouts.any { !it.isWellFormed() || it.isEmpty() }) return false
    val intersectingCutouts = cutouts.filter { candidate.intersects(it) }
    if (intersectingCutouts.any { it.left < candidate.left || it.right > candidate.right }) {
      return false
    }

    // Reserve a height-derived content zone on both sides of every intersecting camera.
    // This is device-independent and leaves room for the layout pass to protect the percent.
    val minimumContentZone = candidate.height
    return intersectingCutouts.all { cutout ->
      cutout.left - candidate.left >= minimumContentZone &&
        candidate.right - cutout.right >= minimumContentZone
    }
  }

  private fun belowStatusBarBounds(request: OverlayGeometryRequest): OverlayRect? {
    val left = request.availableBounds.left + (request.availableBounds.width - request.widthPx) / 2
    val top = maxOf(request.availableBounds.top, request.statusBarBounds.bottom) +
      request.verticalOffsetPx
    val candidate = OverlayRect(
      left = left,
      top = top,
      right = left + request.widthPx,
      bottom = top + request.heightPx,
    )
    return candidate.takeIf {
      request.availableBounds.contains(it) && it.top >= request.statusBarBounds.bottom
    }
  }

  private fun visible(
    request: OverlayGeometryRequest,
    effectivePosition: IslandPosition,
    bounds: OverlayRect,
  ) = OverlayGeometryResult(
    requestedPosition = request.requestedPosition,
    effectivePosition = effectivePosition,
    visible = true,
    bounds = bounds,
    fallbackReason = OverlayFallbackReason.NONE,
  )

  private fun hidden(
    request: OverlayGeometryRequest,
    reason: OverlayFallbackReason,
  ) = OverlayGeometryResult(
    requestedPosition = request.requestedPosition,
    effectivePosition = null,
    visible = false,
    bounds = null,
    fallbackReason = reason,
  )
}
