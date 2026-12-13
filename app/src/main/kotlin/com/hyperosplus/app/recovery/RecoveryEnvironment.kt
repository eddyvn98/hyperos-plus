package com.hyperosplus.app.recovery

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

data class RecoveryEnvironment(
  val overlayAllowed: Boolean,
  val notificationsAllowed: Boolean,
  val backgroundRestricted: Boolean,
  val batteryExempt: Boolean,
) {
  val conditions: RecoveryConditions
    get() = RecoveryConditions(overlayAllowed, notificationsAllowed, backgroundRestricted)

  companion object {
    fun read(context: Context): RecoveryEnvironment = RecoveryEnvironment(
      overlayAllowed = Settings.canDrawOverlays(context),
      notificationsAllowed = ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED &&
        NotificationManagerCompat.from(context).areNotificationsEnabled(),
      backgroundRestricted = context.getSystemService(ActivityManager::class.java).isBackgroundRestricted,
      batteryExempt = context.getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(context.packageName),
    )
  }
}
