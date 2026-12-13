package com.hyperosplus.app.quicktools

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

class QuickToolsTile : TileService() {
  override fun onStartListening() {
    super.onStartListening()
    qsTile?.apply {
      state = Tile.STATE_INACTIVE
      label = getString(com.hyperosplus.app.R.string.quick_tools_tile)
      subtitle = "Open favorite apps"
      updateTile()
    }
  }

  override fun onClick() {
    super.onClick()
    if (isLocked) {
      unlockAndRun { openTools() }
    } else {
      openTools()
    }
  }

  @Suppress("DEPRECATION")
  private fun openTools() {
    if (isLocked) return
    val intent = Intent(this, QuickToolsActivity::class.java)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    try {
      if (Build.VERSION.SDK_INT >= 34) {
        val pending = PendingIntent.getActivity(
          this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivityAndCollapse(pending)
      } else {
        startActivityAndCollapse(intent)
      }
    } catch (_: RuntimeException) {
      Toast.makeText(this, "Open HyperOS Plus Tools from the launcher", Toast.LENGTH_SHORT).show()
    }
  }
}
