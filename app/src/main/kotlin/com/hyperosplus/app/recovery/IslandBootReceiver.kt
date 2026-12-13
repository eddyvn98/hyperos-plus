package com.hyperosplus.app.recovery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.hyperosplus.app.service.IslandForegroundService

/** Credential-protected BOOT_COMPLETED only. No retry or background activity launch. */
class IslandBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
    if (!RecoveryPolicy.canRestore(
        RecoveryStore(context).read(), RecoveryTrigger.BOOT, RecoveryEnvironment.read(context),
      )
    ) return
    try {
      IslandForegroundService.restoreAfterBoot(context)
    } catch (_: RuntimeException) {
      Log.w("HyperIsland", "Boot recovery denied by Android or OEM policy")
    }
  }
}
