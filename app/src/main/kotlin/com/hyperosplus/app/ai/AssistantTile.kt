package com.hyperosplus.app.ai

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

class AssistantTile : TileService() {
  override fun onStartListening() {
    super.onStartListening()
    qsTile?.apply { state = Tile.STATE_INACTIVE; label = "AI Assistant"; updateTile() }
  }

  override fun onClick() {
    super.onClick()
    if (isLocked) unlockAndRun { open() } else open()
  }

  @Suppress("DEPRECATION")
  private fun open() {
    if (isLocked) return
    val intent = Intent(this, AssistantActivity::class.java)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    try {
      if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(
        this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
      else startActivityAndCollapse(intent)
    } catch (_: RuntimeException) {
      Toast.makeText(this, "Mở HyperOS AI từ launcher", Toast.LENGTH_SHORT).show()
    }
  }
}
