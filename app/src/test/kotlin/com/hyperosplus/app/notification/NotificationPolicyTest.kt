package com.hyperosplus.app.notification

import com.hyperosplus.app.island.IslandMode
import com.hyperosplus.app.island.IslandState
import org.junit.Assert.*
import org.junit.Test

class NotificationPolicyTest {
  @Test fun repeatedKeyDoesNotAlertUntilRemoved() {
    val dedup = NotificationDeduplicator()
    assertTrue(dedup.rememberNew("synthetic-a"))
    assertFalse(dedup.rememberNew("synthetic-a"))
    dedup.forget("synthetic-a")
    assertTrue(dedup.rememberNew("synthetic-a"))
  }

  @Test fun sessionResetClearsKeys() {
    val dedup = NotificationDeduplicator()
    dedup.rememberNew("synthetic-a")
    dedup.clear()
    assertTrue(dedup.rememberNew("synthetic-a"))
  }

  @Test fun dedupIsBounded() {
    val dedup = NotificationDeduplicator(2)
    assertTrue(dedup.rememberNew("a"))
    assertTrue(dedup.rememberNew("b"))
    assertFalse(dedup.rememberNew("c"))
    assertFalse(dedup.rememberNew("a"))
    dedup.forget("b")
    assertTrue(dedup.rememberNew("c"))
  }

  @Test fun notificationRendererUsesOnlyAppLabelAndNew() {
    val state = IslandState(IslandMode.NOTIFICATION, 82, "Zalo")
    assertEquals("Zalo", state.displayLabel)
    assertEquals("New", state.displayValue)
    assertEquals("82%", IslandState(IslandMode.CHARGING, 82).displayValue)
  }

  @Test fun supportedAppsExcludeOwnPackageAndSystemUi() {
    assertFalse("com.hyperosplus.app" in NotificationApps.labels)
    assertFalse("com.android.systemui" in NotificationApps.labels)
  }
}
