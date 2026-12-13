package com.hyperosplus.app.media

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Button

/** Native accessible controls with stable layout: no cutout overlap or width animation. */
class MediaIslandView(
  context: Context,
  snapshot: MediaSnapshot,
  onCommand: (MediaCommand) -> Unit,
  onClose: () -> Unit,
) : LinearLayout(context) {
  init {
    orientation = VERTICAL
    setPadding(dp(12), dp(4), dp(12), dp(4))
    background = GradientDrawable(
      GradientDrawable.Orientation.TL_BR,
      intArrayOf(Color.rgb(22, 25, 31), Color.rgb(13, 16, 21)),
    ).apply {
      cornerRadius = dp(22).toFloat()
      setStroke(dp(1), Color.argb(95, 170, 166, 255))
    }

    val header = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    val labels = LinearLayout(context).apply {
      orientation = VERTICAL
      gravity = Gravity.CENTER_VERTICAL
    }
    val title = TextView(context).apply {
      text = snapshot.title
      setTextColor(Color.WHITE)
      textSize = 14f
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      includeFontPadding = false
    }
    labels.addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    if (snapshot.artist.isNotBlank()) {
      val artist = TextView(context).apply {
        text = snapshot.artist
        setTextColor(Color.rgb(195, 198, 208))
        textSize = 12f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
      }
      labels.addView(artist, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    header.addView(labels, LayoutParams(0, dp(48), 1f))
    val close = Button(context).apply {
      text = "×"
      contentDescription = "Close media island"
      minWidth = 0
      minHeight = 0
      minimumWidth = 0
      minimumHeight = 0
      setPadding(0, 0, 0, 0)
      setOnClickListener { onClose() }
    }
    header.addView(close, LayoutParams(dp(48), dp(48)))
    addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))

    val controls = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER
    }
    fun addControl(label: String, description: String, command: MediaCommand) {
      val button = Button(context).apply {
        text = label
        contentDescription = description
        isEnabled = snapshot.actions.supports(command)
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(4), 0, dp(4), 0)
        setOnClickListener { onCommand(command) }
      }
      controls.addView(button, LayoutParams(0, dp(48), 1f))
    }
    addControl("⏮", "Previous track", MediaCommand.PREVIOUS)
    if (snapshot.playing) addControl("Ⅱ", "Pause", MediaCommand.PAUSE)
    else addControl("▶", "Play", MediaCommand.PLAY)
    addControl("⏭", "Next track", MediaCommand.NEXT)
    addView(controls, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
