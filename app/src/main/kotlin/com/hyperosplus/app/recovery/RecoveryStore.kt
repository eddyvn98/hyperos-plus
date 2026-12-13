package com.hyperosplus.app.recovery

import android.content.Context
import android.content.SharedPreferences

/**
 * Only user intent and opt-in flags. Synchronous tiny writes ensure Stop is persisted
 * before the foreground service is removed, and boot does not need asynchronous work.
 * No event data, notification keys, media metadata, timers, or recovery history.
 */
class RecoveryStore(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences(
    "island_recovery", Context.MODE_PRIVATE,
  )

  fun read(): RecoveryPreferences = try {
    RecoveryPreferences(
      armed = prefs.getBoolean(ARMED, false),
      processRecovery = prefs.getBoolean(PROCESS, false),
      bootRecovery = prefs.getBoolean(BOOT, false),
    )
  } catch (_: RuntimeException) {
    RecoveryPreferences()
  }

  fun setArmed(value: Boolean): Boolean = write { putBoolean(ARMED, value) }
  fun setProcessRecovery(value: Boolean): Boolean = write { putBoolean(PROCESS, value) }
  fun setBootRecovery(value: Boolean): Boolean = write { putBoolean(BOOT, value) }

  fun resetOptions(): Boolean = write {
    putBoolean(PROCESS, false)
    putBoolean(BOOT, false)
  }

  private fun write(block: SharedPreferences.Editor.() -> Unit): Boolean = try {
    prefs.edit().apply(block).commit()
  } catch (_: RuntimeException) {
    false
  }

  private companion object {
    const val ARMED = "armed"
    const val PROCESS = "process_recovery"
    const val BOOT = "boot_recovery"
  }
}
