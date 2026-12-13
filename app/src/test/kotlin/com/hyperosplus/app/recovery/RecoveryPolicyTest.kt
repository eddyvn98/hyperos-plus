package com.hyperosplus.app.recovery

import org.junit.Assert.*
import org.junit.Test

class RecoveryPolicyTest {
  private val allowed = RecoveryConditions(true, true, false)
  private val armed = RecoveryPreferences(true, true, true)

  @Test fun defaultsNeverRecover() {
    RecoveryTrigger.entries.forEach {
      assertFalse(RecoveryPolicy.canRestore(RecoveryPreferences(), it, allowed))
    }
  }

  @Test fun stoppedNeverRecoversEvenIfOptedIn() {
    RecoveryTrigger.entries.forEach {
      assertFalse(RecoveryPolicy.canRestore(armed.copy(armed = false), it, allowed))
    }
  }

  @Test fun processAndBootAreIndependent() {
    val processOnly = armed.copy(bootRecovery = false)
    val bootOnly = armed.copy(processRecovery = false)
    assertTrue(RecoveryPolicy.canRestore(processOnly, RecoveryTrigger.SYSTEM_RESTART, allowed))
    assertFalse(RecoveryPolicy.canRestore(processOnly, RecoveryTrigger.BOOT, allowed))
    assertFalse(RecoveryPolicy.canRestore(bootOnly, RecoveryTrigger.SYSTEM_RESTART, allowed))
    assertTrue(RecoveryPolicy.canRestore(bootOnly, RecoveryTrigger.BOOT, allowed))
  }

  @Test fun permissionsAndBackgroundRestrictionsFailClosed() {
    RecoveryTrigger.entries.forEach {
      assertFalse(RecoveryPolicy.canRestore(armed, it, allowed.copy(overlayAllowed = false)))
      assertFalse(RecoveryPolicy.canRestore(armed, it, allowed.copy(notificationsAllowed = false)))
      assertFalse(RecoveryPolicy.canRestore(armed, it, allowed.copy(backgroundRestricted = true)))
      assertTrue(RecoveryPolicy.canRestore(armed, it, allowed))
    }
  }
}
