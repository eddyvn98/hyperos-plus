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
    contentDescription = when (newState.mode) {
      IslandMode.CHARGING -> "Charging, battery ${newState.batteryPercent} percent"
      IslandMode.PREVIEW -> "HyperIsland preview, battery ${newState.batteryPercent} percent"
    }
    updateLayout()
    invalidate()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    updateLayout()
  }

  override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
    super.onLayout(changed, left, top, right, bottom)
    val location = IntArray(2)
    getLocationOnScreen(location)
    cameraGap = displayCutouts.firstOrNull { cutout ->
      cutout.left < location[0] + width && cutout.right > location[0] &&
        cutout.top < location[1] + height && cutout.bottom > location[1]
    }?.let { cutout ->
      RectF(
        cutout.left - location[0].toFloat(),
        cutout.top - location[1].toFloat(),
        cutout.right - location[0].toFloat(),
        cutout.bottom - location[1].toFloat(),
      )
    }
    updateLayout()
  }

  override fun onDetachedFromWindow() {
    pulseAnimator.cancel()
    super.onDetachedFromWindow()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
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
    }
    canvas.drawRoundRect(bounds, radius, radius, backgroundPaint)
    drawDynamicLight(canvas, layout, accentColor, radius)
    borderPaint.shader = LinearGradient(
      bounds.left,
      bounds.top,
      bounds.right,
      bounds.bottom,
      Color.argb(48, 255, 255, 255),
      Color.argb(16, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
      Shader.TileMode.CLAMP,
    )
    canvas.drawRoundRect(bounds, radius, radius, borderPaint)
    layout.icon?.let { drawIcon(canvas, it, accentColor) }
    drawText(canvas, layout)
  }

  private fun updateLayout() {
    if (width <= 0 || height <= 0) {
      currentLayout = null
      updatePulseAnimation()
      return
    }
    val density = resources.displayMetrics.density
    val label = when (state.mode) {
      IslandMode.CHARGING -> "Charging"
      IslandMode.PREVIEW -> "HyperIsland"
    }
    val percent = "${state.batteryPercent}%"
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
    updatePulseAnimation()
  }

  private fun drawDynamicLight(canvas: Canvas, layout: IslandLayout, accentColor: Int, radius: Float) {
    val icon = layout.icon ?: return
    lightPaint.shader = RadialGradient(
      icon.centerX,
      icon.centerY,
      bounds.height() * 1.2f,
      Color.argb(54, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
      Color.TRANSPARENT,
      Shader.TileMode.CLAMP,
    )
    lightPaint.alpha = if (state.mode == IslandMode.CHARGING && chargingAnimation) {
      (190 + pulse * 65).toInt()
    } else {
      190
    }
    canvas.drawRoundRect(bounds, radius, radius, lightPaint)
  }

  private fun drawText(canvas: Canvas, layout: IslandLayout) {
    layout.label?.let { region ->
      val label = when (state.mode) {
        IslandMode.CHARGING -> "Charging"
        IslandMode.PREVIEW -> "HyperIsland"
      }
      secondaryTextPaint.textSize = region.textSizePx
      val fitted = TextUtils.ellipsize(
        label,
        secondaryTextPaint,
        region.maxWidthPx,
        TextUtils.TruncateAt.END,
      )
      if (fitted.isNotEmpty()) {
        canvas.drawText(
          fitted.toString(),
          region.left,
          region.centerY - (secondaryTextPaint.descent() + secondaryTextPaint.ascent()) / 2f,
          secondaryTextPaint,
        )
      }
    }
    layout.percent?.let { region ->
      textPaint.textSize = region.textSizePx
      canvas.drawText(
        "${state.batteryPercent}%",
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
      IslandMode.PREVIEW -> {
        canvas.drawCircle(icon.centerX, icon.centerY, icon.radiusPx * 0.52f, accentPaint)
      }
    }
  }

  private fun updatePulseAnimation() {
    val shouldAnimate = isAttachedToWindow &&
      state.mode == IslandMode.CHARGING &&
      chargingAnimation &&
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
