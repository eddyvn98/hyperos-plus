package com.hyperosplus.app.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.max

class IslandView(context: Context) : View(context) {
  private val layoutCalculator = IslandLayoutCalculator()
  private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(238, 13, 16, 19)
    style = Paint.Style.FILL
  }
  private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.argb(38, 255, 255, 255)
    style = Paint.Style.STROKE
    strokeWidth = max(1f, resources.displayMetrics.density * 0.5f)
  }
  private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
  }
  private val secondaryTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.rgb(218, 222, 226)
  }
  private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val bounds = RectF()
  private val bolt = Path()
  private var state = IslandState(IslandMode.PREVIEW, 100)
  private var chargingAnimation = true
  private var displayCutouts: List<Rect> = emptyList()
  private var cameraGap: RectF? = null
  private var currentLayout: IslandLayout? = null
  private val screenLocation = IntArray(2)
  private var lastX = Int.MIN_VALUE
  private var lastY = Int.MIN_VALUE
  private var lastWidth = -1
  private var lastHeight = -1
  private var layoutDirty = true
  private var fittedLabel = ""
  private var lastFontScale = -1f
  private var lastDensity = -1f
  internal val layoutDiagnostics: String
    get() = currentLayout?.let {
      "capsule=${it.capsuleBounds} icon=${it.icon != null} percent=${it.percent} cameraGap=$cameraGap"
    } ?: "null cameraGap=$cameraGap"
  private var pulse = 0f
  private val pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
    duration = 900
    repeatCount = ValueAnimator.INFINITE
    interpolator = LinearInterpolator()
    addUpdateListener {
      pulse = it.animatedValue as Float
      invalidate()
    }
  }

  fun bind(newState: IslandState, animateCharging: Boolean, cutouts: List<Rect>) {
    state = newState
    chargingAnimation = animateCharging
    displayCutouts = cutouts.filter { it.width() > 0 && it.height() > 0 }
    lastX = Int.MIN_VALUE
    layoutDirty = true
    contentDescription = when (newState.mode) {
      IslandMode.CHARGING -> "Charging, battery ${newState.batteryPercent} percent"
      IslandMode.PREVIEW -> "HyperIsland preview, battery ${newState.batteryPercent} percent"
      IslandMode.NOTIFICATION -> "${newState.displayLabel}: new notification"
    }
    updateLayout()
    invalidate()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    layoutDirty = true
    refreshGeometry()
    updateLayout()
  }

  override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
    super.onLayout(changed, left, top, right, bottom)
    refreshGeometry()
    updateLayout()
  }

  private fun refreshGeometry() {
    if (!isAttachedToWindow) return
    getLocationOnScreen(screenLocation)
    val x = screenLocation[0]
    val y = screenLocation[1]
    if (x == lastX && y == lastY && width == lastWidth && height == lastHeight) return
    lastX = x
    lastY = y
    lastWidth = width
    lastHeight = height
    cameraGap = displayCutouts.firstOrNull { cutout ->
      cutout.left < x + width && cutout.right > x &&
        cutout.top < y + height && cutout.bottom > y
    }?.let { cutout ->
      RectF(
        cutout.left - x.toFloat(), cutout.top - y.toFloat(),
        cutout.right - x.toFloat(), cutout.bottom - y.toFloat(),
      )
    }
    layoutDirty = true
  }

  override fun onDetachedFromWindow() {
    pulseAnimator.cancel()
    super.onDetachedFromWindow()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    // WindowManager can move the window independently of the local View layout.
    // Recompute geometry only when the actual location/size changes.
    refreshGeometry()
    updateLayout()
    val layout = currentLayout ?: return
    bounds.set(
      layout.capsuleBounds.left,
      layout.capsuleBounds.top,
      layout.capsuleBounds.right,
      layout.capsuleBounds.bottom,
    )
    val radius = bounds.height() / 2f
    val accentColor = when (state.mode) {
      IslandMode.CHARGING -> Color.rgb(126, 239, 155)
      IslandMode.PREVIEW -> Color.rgb(112, 213, 230)
      IslandMode.NOTIFICATION -> Color.rgb(174, 166, 255)
    }
    canvas.drawRoundRect(bounds, radius, radius, backgroundPaint)
    drawDynamicLight(canvas, layout, radius)
    canvas.drawRoundRect(bounds, radius, radius, borderPaint)
    layout.icon?.let { drawIcon(canvas, it, accentColor) }
    drawText(canvas, layout)
  }

  private fun updateLayout() {
    if (width <= 0 || height <= 0) {
      currentLayout = null
      layoutDirty = true
      updatePulseAnimation()
      return
    }
    val density = resources.displayMetrics.density
    val fontScale = resources.configuration.fontScale
    if (!layoutDirty && density == lastDensity && fontScale == lastFontScale) return
    layoutDirty = false
    lastDensity = density
    lastFontScale = fontScale
    val label = state.displayLabel
    val percent = state.displayValue
    measurePaint.typeface = secondaryTextPaint.typeface
    measurePaint.textSize = LABEL_TEXT_SIZE_SP * density
    val labelWidth = measurePaint.measureText(label)
    measurePaint.typeface = textPaint.typeface
    measurePaint.textSize = PERCENT_TEXT_SIZE_SP * density
    val percentWidth = measurePaint.measureText(percent)
    currentLayout = layoutCalculator.calculate(
      IslandLayoutInput(
        measuredWidthPx = width,
        measuredHeightPx = height,
        cameraGap = cameraGap?.toIslandRect(),
        density = density,
        scaledDensity = density * resources.configuration.fontScale,
        fontScale = resources.configuration.fontScale,
        labelWidthAtDensityPx = labelWidth,
        percentWidthAtDensityPx = percentWidth,
      ),
    )
    currentLayout?.let { layout ->
      val capsule = layout.capsuleBounds
      val accentColor = when (state.mode) {
        IslandMode.CHARGING -> Color.rgb(126, 239, 155)
        IslandMode.PREVIEW -> Color.rgb(112, 213, 230)
        IslandMode.NOTIFICATION -> Color.rgb(174, 166, 255)
      }
      borderPaint.shader = LinearGradient(
        capsule.left, capsule.top, capsule.right, capsule.bottom,
        Color.argb(48, 255, 255, 255),
        Color.argb(16, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
        Shader.TileMode.CLAMP,
      )
      lightPaint.shader = layout.icon?.let { icon ->
        RadialGradient(
          icon.centerX, icon.centerY, capsule.height * 1.2f,
          Color.argb(54, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
          Color.TRANSPARENT, Shader.TileMode.CLAMP,
        )
      }
      fittedLabel = layout.label?.let { region ->
        secondaryTextPaint.textSize = region.textSizePx
        TextUtils.ellipsize(label, secondaryTextPaint, region.maxWidthPx,
          TextUtils.TruncateAt.END).toString()
      }.orEmpty()
    }
    updatePulseAnimation()
  }

  private fun drawDynamicLight(canvas: Canvas, layout: IslandLayout, radius: Float) {
    if (layout.icon == null || lightPaint.shader == null) return
    lightPaint.alpha = if (state.mode == IslandMode.CHARGING && chargingAnimation) {
      (190 + pulse * 65).toInt()
    } else {
      190
    }
    canvas.drawRoundRect(bounds, radius, radius, lightPaint)
  }

  private fun drawText(canvas: Canvas, layout: IslandLayout) {
    layout.label?.let { region ->
      secondaryTextPaint.textSize = region.textSizePx
      if (fittedLabel.isNotEmpty()) {
        canvas.drawText(
          fittedLabel,
          region.left,
          region.centerY - (secondaryTextPaint.descent() + secondaryTextPaint.ascent()) / 2f,
          secondaryTextPaint,
        )
      }
    }
    layout.percent?.let { region ->
      textPaint.textSize = region.textSizePx
      canvas.drawText(
        state.displayValue,
        region.left,
        region.centerY - (textPaint.descent() + textPaint.ascent()) / 2f,
        textPaint,
      )
    }
  }

  private fun drawIcon(canvas: Canvas, icon: IslandIconRegion, accentColor: Int) {
    val density = resources.displayMetrics.density
    val pulseOffset = if (state.mode == IslandMode.CHARGING && chargingAnimation) {
      pulse * 1.5f * density
    } else {
      0f
    }
    accentPaint.style = Paint.Style.STROKE
    accentPaint.strokeWidth = 2 * density
    accentPaint.color = accentColor
    accentPaint.alpha = if (state.mode == IslandMode.CHARGING && chargingAnimation) {
      (255 * (1f - pulse * 0.45f)).toInt()
    } else {
      255
    }
    canvas.drawCircle(icon.centerX, icon.centerY, icon.radiusPx + pulseOffset, accentPaint)

    accentPaint.style = Paint.Style.FILL
    accentPaint.alpha = 255
    when (state.mode) {
      IslandMode.CHARGING -> {
        val unit = icon.radiusPx / 5f
        bolt.reset()
        bolt.moveTo(icon.centerX + unit, icon.centerY - icon.radiusPx * 0.75f)
        bolt.lineTo(icon.centerX - icon.radiusPx * 0.48f, icon.centerY + unit)
        bolt.lineTo(icon.centerX - unit * 0.3f, icon.centerY + unit)
        bolt.lineTo(icon.centerX - unit, icon.centerY + icon.radiusPx * 0.75f)
        bolt.lineTo(icon.centerX + icon.radiusPx * 0.48f, icon.centerY - unit)
        bolt.lineTo(icon.centerX + unit * 0.3f, icon.centerY - unit)
        bolt.close()
        canvas.drawPath(bolt, accentPaint)
      }
      IslandMode.PREVIEW, IslandMode.NOTIFICATION -> {
        canvas.drawCircle(icon.centerX, icon.centerY, icon.radiusPx * 0.52f, accentPaint)
      }
    }
  }

  private fun updatePulseAnimation() {
    val shouldAnimate = isAttachedToWindow &&
      state.mode == IslandMode.CHARGING &&
      chargingAnimation &&
      ValueAnimator.areAnimatorsEnabled() &&
      currentLayout?.icon != null
    if (shouldAnimate) {
      if (!pulseAnimator.isStarted) pulseAnimator.start()
    } else {
      pulseAnimator.cancel()
      pulse = 0f
    }
  }

  private fun RectF.toIslandRect(): IslandRectF = IslandRectF(left, top, right, bottom)

  private companion object {
    const val LABEL_TEXT_SIZE_SP = 12f
    const val PERCENT_TEXT_SIZE_SP = 13f
  }
}
