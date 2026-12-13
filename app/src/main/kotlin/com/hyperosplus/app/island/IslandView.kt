package com.hyperosplus.app.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.LinearInterpolator

class IslandView(context: Context) : View(context) {
  private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.rgb(16, 17, 22)
    style = Paint.Style.FILL
  }
  private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    textSize = 13 * resources.displayMetrics.scaledDensity
    typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
  }
  private val secondaryTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.rgb(210, 213, 222)
    textSize = 12 * resources.displayMetrics.scaledDensity
  }
  private val bounds = RectF()
  private val bolt = Path()
  private var state = IslandState(IslandMode.PREVIEW, 100)
  private var chargingAnimation = true
  private var displayCutouts: List<Rect> = emptyList()
  private var cameraGap: RectF? = null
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
    updatePulseAnimation()
    invalidate()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    updatePulseAnimation()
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
  }

  override fun onDetachedFromWindow() {
    pulseAnimator.cancel()
    super.onDetachedFromWindow()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val density = resources.displayMetrics.density
    val horizontalInset = density
    bounds.set(horizontalInset, horizontalInset, width - horizontalInset, height - horizontalInset)
    canvas.drawRoundRect(bounds, height / 2f, height / 2f, backgroundPaint)

    val accentColor = when (state.mode) {
      IslandMode.CHARGING -> Color.rgb(126, 255, 155)
      IslandMode.PREVIEW -> Color.rgb(112, 222, 255)
    }
    val centerY = height / 2f
    val iconX = height * 0.48f
    val radius = height * 0.19f
    val percent = "${state.batteryPercent}%"
    val gap = cameraGap
    val label = when {
      gap != null && state.mode == IslandMode.PREVIEW -> "Island"
      state.mode == IslandMode.CHARGING -> "Charging"
      else -> "HyperIsland"
    }
    val labelBaseline = centerY - (textPaint.descent() + textPaint.ascent()) / 2f
    val hasFullWidth = width >= 135 * density
    val percentWidth = textPaint.measureText(percent)
    val percentX = width - percentWidth - height * 0.38f
    val percentIsClear = gap == null || percentX >= gap.right + 8 * density

    if (gap == null) drawIcon(canvas, iconX, centerY, radius, accentColor)

    if (hasFullWidth) {
      val textX = if (gap == null) iconX + radius + 9 * density else 14 * density
      val availableWidth = when {
        gap != null -> gap.left - textX - 8 * density
        else -> percentX - textX - 8 * density
      }
      if (availableWidth > 0) {
        val fittedLabel = TextUtils.ellipsize(label, secondaryTextPaint, availableWidth, TextUtils.TruncateAt.END)
        canvas.drawText(fittedLabel.toString(), textX, labelBaseline, secondaryTextPaint)
      }
      if (percentIsClear) canvas.drawText(percent, percentX, labelBaseline, textPaint)
    } else if (gap == null) {
      canvas.drawText(percent, iconX + radius + 9 * density, labelBaseline, textPaint)
    }
  }

  private fun drawIcon(canvas: Canvas, iconX: Float, centerY: Float, radius: Float, accentColor: Int) {
    val density = resources.displayMetrics.density
    accentPaint.style = Paint.Style.STROKE
    accentPaint.strokeWidth = 2 * density
    accentPaint.color = accentColor
    accentPaint.alpha = if (state.mode == IslandMode.CHARGING && chargingAnimation) {
      (255 * (1f - pulse * 0.55f)).toInt()
    } else {
      255
    }
    canvas.drawCircle(iconX, centerY, radius + pulse * 2 * density, accentPaint)

    accentPaint.style = Paint.Style.FILL
    accentPaint.alpha = 255
    when (state.mode) {
      IslandMode.CHARGING -> {
        val unit = radius / 5f
        bolt.reset()
        bolt.moveTo(iconX + unit, centerY - radius * 0.75f)
        bolt.lineTo(iconX - radius * 0.48f, centerY + unit)
        bolt.lineTo(iconX - unit * 0.3f, centerY + unit)
        bolt.lineTo(iconX - unit, centerY + radius * 0.75f)
        bolt.lineTo(iconX + radius * 0.48f, centerY - unit)
        bolt.lineTo(iconX + unit * 0.3f, centerY - unit)
        bolt.close()
        canvas.drawPath(bolt, accentPaint)
      }
      IslandMode.PREVIEW -> canvas.drawCircle(iconX, centerY, radius * 0.52f, accentPaint)
    }
  }

  private fun updatePulseAnimation() {
    if (isAttachedToWindow && state.mode == IslandMode.CHARGING && chargingAnimation) {
      if (!pulseAnimator.isStarted) pulseAnimator.start()
    } else {
      pulseAnimator.cancel()
      pulse = 0f
    }
  }
}
