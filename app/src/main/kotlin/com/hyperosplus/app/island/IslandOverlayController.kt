package com.hyperosplus.app.island

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import com.hyperosplus.app.core.IslandPosition
import com.hyperosplus.app.core.IslandSettings

class IslandOverlayController(private val context: Context) {
  private val windowManager = context.getSystemService(WindowManager::class.java)
  private val keyguardManager = context.getSystemService(KeyguardManager::class.java)
  private val powerManager = context.getSystemService(PowerManager::class.java)
  private val handler = Handler(Looper.getMainLooper())
  private var islandView: IslandView? = null
  private var layoutParams: WindowManager.LayoutParams? = null
  private var sizeAnimator: ValueAnimator? = null

  fun show(state: IslandState, settings: IslandSettings) {
    if (
      !Settings.canDrawOverlays(context) ||
      keyguardManager.isKeyguardLocked ||
      !powerManager.isInteractive
    ) {
      dismiss(immediate = true)
      return
    }

    dismiss(immediate = true)
    handler.removeCallbacksAndMessages(null)
    val view = IslandView(context).apply {
      bind(
        state,
        settings.chargingAnimation,
        windowManager.currentWindowMetrics.windowInsets.displayCutout?.boundingRects.orEmpty(),
      )
      setOnClickListener { dismiss() }
    }
    val collapsedWidth = dp(56)
    val params = WindowManager.LayoutParams(
      collapsedWidth,
      dp(settings.heightDp),
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
      y = dp(settings.verticalOffsetDp) + when (settings.position) {
        IslandPosition.CAMERA_AREA -> 0
        IslandPosition.BELOW_STATUS_BAR -> statusBarHeightPx()
      }
      layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    try {
      windowManager.addView(view, params)
    } catch (error: RuntimeException) {
      Log.w(TAG, "Unable to add HyperIsland overlay", error)
      return
    }
    islandView = view
    layoutParams = params
    view.alpha = 0f

    if (settings.chargingAnimation || state.mode == IslandMode.PREVIEW) {
      animateWidth(view, params, collapsedWidth, dp(settings.widthDp), APPEAR_DURATION) {
        handler.postDelayed({ dismiss() }, VISIBLE_DURATION)
      }
      view.animate().alpha(1f).setDuration(APPEAR_DURATION).start()
    } else {
      params.width = dp(settings.widthDp)
      view.alpha = 1f
      windowManager.updateViewLayout(view, params)
      handler.postDelayed({ dismiss() }, VISIBLE_DURATION)
    }
    logWindowPlacement(view, settings)
  }

  fun dismiss(immediate: Boolean = false) {
    handler.removeCallbacksAndMessages(null)
    sizeAnimator?.removeAllListeners()
    sizeAnimator?.cancel()
    sizeAnimator = null
    val view = islandView ?: return
    val params = layoutParams ?: return
    if (immediate) {
      removeView(view)
      return
    }
    view.animate().cancel()
    ValueAnimator.ofInt(view.width, dp(56)).apply {
      duration = DISMISS_DURATION
      interpolator = AccelerateInterpolator()
      addUpdateListener {
        if (islandView === view) {
          params.width = it.animatedValue as Int
          runCatching { windowManager.updateViewLayout(view, params) }
        }
      }
      addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: android.animation.Animator) {
          if (islandView === view) removeView(view)
        }
      })
      sizeAnimator = this
      start()
    }
    view.animate().alpha(0f).setDuration(DISMISS_DURATION).start()
  }

  private fun animateWidth(
    view: IslandView,
    params: WindowManager.LayoutParams,
    from: Int,
    to: Int,
    duration: Long,
    onEnd: () -> Unit,
  ) {
    ValueAnimator.ofInt(from, to).apply {
      this.duration = duration
      interpolator = DecelerateInterpolator()
      addUpdateListener {
        if (islandView === view) {
          params.width = it.animatedValue as Int
          runCatching { windowManager.updateViewLayout(view, params) }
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

  private fun removeView(view: IslandView) {
    view.animate().cancel()
    runCatching { windowManager.removeView(view) }
    if (islandView === view) {
      islandView = null
      layoutParams = null
      sizeAnimator = null
    }
  }

  private fun logWindowPlacement(view: IslandView, settings: IslandSettings) {
    view.post {
      val location = IntArray(2)
      view.getLocationOnScreen(location)
      val cutouts = windowManager.currentWindowMetrics.windowInsets.displayCutout
        ?.boundingRects?.joinToString { it.toShortString() } ?: "none"
      Log.i(
        TAG,
        "placement=${settings.position} bounds=(${location[0]},${location[1]},${view.width},${view.height}) " +
          "statusBar=${statusBarHeightPx()} cutouts=$cutouts",
      )
    }
  }

  private fun statusBarHeightPx(): Int =
    windowManager.currentWindowMetrics.windowInsets
      .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top

  private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

  private companion object {
    const val TAG = "HyperIsland"
    const val APPEAR_DURATION = 240L
    const val DISMISS_DURATION = 180L
    const val VISIBLE_DURATION = 3_000L
  }
}
