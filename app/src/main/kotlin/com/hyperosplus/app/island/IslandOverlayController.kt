package com.hyperosplus.app.island

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import com.hyperosplus.app.core.IslandPosition
import com.hyperosplus.app.core.IslandSettings
import com.hyperosplus.app.media.MediaSnapshot
import com.hyperosplus.app.media.MediaCommand
import com.hyperosplus.app.media.MediaIslandView

class IslandOverlayController(private val context: Context) {
  private val windowManager = context.getSystemService(WindowManager::class.java)
  private val keyguardManager = context.getSystemService(KeyguardManager::class.java)
  private val powerManager = context.getSystemService(PowerManager::class.java)
  private val geometryResolver = OverlayGeometryResolver()
  private val handler = Handler(Looper.getMainLooper())
  private var islandView: View? = null
  private var layoutParams: WindowManager.LayoutParams? = null
  private var sizeAnimator: ValueAnimator? = null
  private var onFinished: (() -> Unit)? = null

  fun show(
    state: IslandState,
    settings: IslandSettings,
    onFinished: () -> Unit,
  ): Boolean {
    dismiss(immediate = true)
    if (
      !Settings.canDrawOverlays(context) ||
      keyguardManager.isKeyguardLocked ||
      !powerManager.isInteractive ||
      context.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT
    ) {
      return false
    }

    val resolution = resolveGeometry(settings, settings.position)
    if (!resolution.visible || resolution.effectivePosition == null || resolution.bounds == null) {
      Log.w(
        TAG,
        "Overlay hidden: requested=${resolution.requestedPosition} " +
          "reason=${resolution.fallbackReason}",
      )
      return false
    }

    this.onFinished = onFinished
    var effectiveResolution = resolution
    var attached = attach(state, settings, effectiveResolution)
    if (!attached && resolution.effectivePosition == IslandPosition.CAMERA_AREA) {
      Log.w(TAG, "Camera overlay attachment failed; falling back below status bar")
      effectiveResolution = resolveGeometry(settings, IslandPosition.BELOW_STATUS_BAR).copy(
        requestedPosition = settings.position,
        fallbackReason = OverlayFallbackReason.CAMERA_ATTACHMENT_FAILED,
      )
      if (effectiveResolution.visible && effectiveResolution.bounds != null) {
        attached = attach(state, settings, effectiveResolution)
      }
    }
    if (!attached) {
      this.onFinished = null
      Log.w(
        TAG,
        "Overlay attachment failed: requested=${settings.position} " +
          "effective=${effectiveResolution.effectivePosition} " +
          "reason=${effectiveResolution.fallbackReason}",
      )
      return false
    }

    val view = islandView ?: return false
    val params = layoutParams ?: return false
    val bounds = effectiveResolution.bounds ?: return false
    val collapsedWidth = dp(56)
    if (ValueAnimator.areAnimatorsEnabled() &&
      (settings.chargingAnimation || state.mode == IslandMode.PREVIEW)
    ) {
      animateWidth(
        view = view,
        params = params,
        from = collapsedWidth,
        to = bounds.width,
        centerX = bounds.left + bounds.width / 2,
        duration = APPEAR_DURATION,
      ) {
        handler.postDelayed({ dismiss(notifyFinished = true) }, VISIBLE_DURATION)
      }
      if (islandView !== view) return false
      view.animate().alpha(1f).setDuration(APPEAR_DURATION).start()
    } else {
      params.width = bounds.width
      params.x = bounds.left
      if (!safeUpdateView(view, params)) return false
      view.alpha = 1f
      handler.postDelayed({ dismiss(notifyFinished = true) }, VISIBLE_DURATION)
    }
    logWindowPlacement(view, effectiveResolution)
    return true
  }

  /** Media uses a stable, bounded native control surface below the status bar. */
  fun showMedia(
    snapshot: MediaSnapshot,
    settings: IslandSettings,
    onCommand: (MediaCommand) -> Unit,
    onFinished: () -> Unit,
  ): Boolean {
    dismiss(immediate = true)
    if (!Settings.canDrawOverlays(context) || keyguardManager.isKeyguardLocked ||
      !powerManager.isInteractive ||
      context.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT
    ) return false

    val mediaSettings = settings.copy(
      position = IslandPosition.BELOW_STATUS_BAR,
      widthDp = 304,
      heightDp = 112,
    )
    val resolution = resolveGeometry(mediaSettings, IslandPosition.BELOW_STATUS_BAR)
    val bounds = resolution.bounds ?: return false
    if (!resolution.visible) return false

    val view = MediaIslandView(context, snapshot, onCommand) {
      dismiss(immediate = true, notifyFinished = true)
    }
    val params = WindowManager.LayoutParams(
      bounds.width, bounds.height,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.LEFT
      x = bounds.left
      y = bounds.top
      layoutInDisplayCutoutMode =
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
    }

    if (!safeAddView(view, params)) return false
    islandView = view
    layoutParams = params
    this.onFinished = onFinished
    handler.postDelayed({
      dismiss(immediate = true, notifyFinished = true)
    }, MEDIA_VISIBLE_DURATION)
    return true
  }

  fun dismiss(immediate: Boolean = false, notifyFinished: Boolean = false) {
    handler.removeCallbacksAndMessages(null)
    sizeAnimator?.removeAllListeners()
    sizeAnimator?.cancel()
    sizeAnimator = null
    val view = islandView
    if (view == null) {
      val completion = onFinished
      onFinished = null
      if (notifyFinished) completion?.invoke()
      return
    }
    val params = layoutParams
    if (params == null) {
      removeView(view, notifyFinished)
      return
    }
    if (immediate || view is MediaIslandView || !ValueAnimator.areAnimatorsEnabled()) {
      removeView(view, notifyFinished)
      return
    }
    view.animate().cancel()
    val fixedCenterX = params.x + params.width / 2
    ValueAnimator.ofInt(params.width, dp(56)).apply {
      duration = DISMISS_DURATION
      interpolator = AccelerateInterpolator()
      addUpdateListener {
        if (islandView === view) {
          params.width = it.animatedValue as Int
          params.x = fixedCenterX - params.width / 2
          safeUpdateView(view, params)
        }
      }
      addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: android.animation.Animator) {
          if (islandView === view) removeView(view, notifyFinished)
        }
      })
      sizeAnimator = this
      start()
    }
    if (islandView === view) view.animate().alpha(0f).setDuration(DISMISS_DURATION).start()
  }

  private fun attach(
    state: IslandState,
    settings: IslandSettings,
    resolution: OverlayGeometryResult,
  ): Boolean {
    val bounds = resolution.bounds ?: return false
    val cutouts = windowManager.currentWindowMetrics.windowInsets.displayCutout?.boundingRects.orEmpty()
    val view = IslandView(context).apply {
      bind(state, settings.chargingAnimation, cutouts)
      alpha = 0f
      setOnClickListener { dismiss(notifyFinished = true) }
    }
    val collapsedWidth = dp(56)
    val params = WindowManager.LayoutParams(
      collapsedWidth,
      bounds.height,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.LEFT
      x = bounds.left + (bounds.width - collapsedWidth) / 2
      y = bounds.top
      layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    if (!safeAddView(view, params)) return false
    islandView = view
    layoutParams = params
    return true
  }

  private fun resolveGeometry(
    settings: IslandSettings,
    requestedPosition: IslandPosition,
  ): OverlayGeometryResult {
    val metrics = windowManager.currentWindowMetrics
    val screen = metrics.bounds
    val statusBarTop = metrics.windowInsets
      .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
    return geometryResolver.resolve(
      OverlayGeometryRequest(
        requestedPosition = requestedPosition,
        orientation = context.resources.configuration.orientation.toOverlayOrientation(),
        screenBounds = screen.toOverlayRect(),
        statusBarBounds = OverlayRect(
          left = screen.left,
          top = screen.top,
          right = screen.right,
          bottom = screen.top + statusBarTop,
        ),
        cutoutBounds = metrics.windowInsets.displayCutout?.boundingRects.orEmpty()
          .map { it.toOverlayRect() },
        availableBounds = screen.toOverlayRect(),
        widthPx = dp(settings.widthDp),
        heightPx = dp(settings.heightDp),
        verticalOffsetPx = dp(settings.verticalOffsetDp),
      ),
    )
  }

  private fun animateWidth(
    view: View,
    params: WindowManager.LayoutParams,
    from: Int,
    to: Int,
    centerX: Int,
    duration: Long,
    onEnd: () -> Unit,
  ) {
    ValueAnimator.ofInt(from, to).apply {
      this.duration = duration
      interpolator = DecelerateInterpolator()
      addUpdateListener {
        if (islandView === view) {
          params.width = it.animatedValue as Int
          params.x = centerX - params.width / 2
          safeUpdateView(view, params)
        }
      }
      addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: android.animation.Animator) {
          if (islandView === view) onEnd()
        }
      })
      sizeAnimator = this
      start()
    }
  }

  private fun safeAddView(view: View, params: WindowManager.LayoutParams): Boolean =
    try {
      windowManager.addView(view, params)
      true
    } catch (error: RuntimeException) {
      Log.w(TAG, "Unable to add HyperIsland overlay", error)
      safeRemoveView(view)
      false
    }

  private fun safeUpdateView(view: View, params: WindowManager.LayoutParams): Boolean {
    if (islandView !== view) return false
    return try {
      windowManager.updateViewLayout(view, params)
      true
    } catch (error: RuntimeException) {
      Log.w(TAG, "Unable to update HyperIsland overlay; cleaning up", error)
      handler.removeCallbacksAndMessages(null)
      sizeAnimator?.removeAllListeners()
      sizeAnimator?.cancel()
      sizeAnimator = null
      removeView(view, notifyFinished = true)
      false
    }
  }

  private fun safeRemoveView(view: View) {
    view.visibility = View.INVISIBLE
    try {
      windowManager.removeViewImmediate(view)
    } catch (_: IllegalArgumentException) {
      Log.d(TAG, "Overlay was already detached")
    } catch (error: RuntimeException) {
      Log.w(TAG, "Unable to remove HyperIsland overlay cleanly", error)
    }
  }

  private fun removeView(view: View, notifyFinished: Boolean) {
    view.animate().cancel()
    sizeAnimator?.removeAllListeners()
    sizeAnimator?.cancel()
    sizeAnimator = null
    safeRemoveView(view)
    if (islandView === view) {
      islandView = null
      layoutParams = null
      val completion = onFinished
      onFinished = null
      if (notifyFinished) completion?.invoke()
    }
  }

  private fun logWindowPlacement(view: View, resolution: OverlayGeometryResult) {
    handler.postDelayed({
      val location = IntArray(2)
      view.getLocationOnScreen(location)
      Log.i(
        TAG,
        "requested=${resolution.requestedPosition} effective=${resolution.effectivePosition} " +
          "reason=${resolution.fallbackReason} " +
          "bounds=(${location[0]},${location[1]},${view.width},${view.height}) " +
          "resolved=${resolution.bounds} alpha=${view.alpha} shown=${view.isShown} " +
          "layout=${(view as? IslandView)?.layoutDiagnostics ?: "media"}",
      )
    }, APPEAR_DURATION)
  }

  private fun Int.toOverlayOrientation(): OverlayOrientation = when (this) {
    Configuration.ORIENTATION_PORTRAIT -> OverlayOrientation.PORTRAIT
    Configuration.ORIENTATION_LANDSCAPE -> OverlayOrientation.LANDSCAPE
    else -> OverlayOrientation.UNDEFINED
  }

  private fun Rect.toOverlayRect(): OverlayRect = OverlayRect(left, top, right, bottom)

  private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

  private companion object {
    const val TAG = "HyperIsland"
    const val APPEAR_DURATION = 240L
    const val DISMISS_DURATION = 180L
    const val VISIBLE_DURATION = 3_000L
    const val MEDIA_VISIBLE_DURATION = 8_000L
  }
}
