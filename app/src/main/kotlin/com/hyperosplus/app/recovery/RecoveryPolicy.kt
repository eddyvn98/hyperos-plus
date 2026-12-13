package com.hyperosplus.app.recovery

data class RecoveryPreferences(
  val armed: Boolean = false,
  val processRecovery: Boolean = false,
  val bootRecovery: Boolean = false,
)

enum class RecoveryTrigger { SYSTEM_RESTART, BOOT }

data class RecoveryConditions(
  val overlayAllowed: Boolean,
  val notificationsAllowed: Boolean,
  val backgroundRestricted: Boolean,
)

object RecoveryPolicy {
  fun canRestore(
    preferences: RecoveryPreferences,
    trigger: RecoveryTrigger,
    conditions: RecoveryConditions,
  ): Boolean {
    val optedIn = when (trigger) {
      RecoveryTrigger.SYSTEM_RESTART -> preferences.processRecovery
      RecoveryTrigger.BOOT -> preferences.bootRecovery
    }
    return preferences.armed && optedIn &&
      conditions.overlayAllowed && conditions.notificationsAllowed &&
      !conditions.backgroundRestricted
  }

  fun canRestore(
    preferences: RecoveryPreferences,
    trigger: RecoveryTrigger,
    environment: RecoveryEnvironment,
  ): Boolean = canRestore(preferences, trigger, environment.conditions)
}
