package com.hyperosplus.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandEventCoordinatorTest {

  @Test
  fun previewFromStopped_completesToStopped() {
    val coordinator = IslandEventCoordinator()

    val ticket = coordinator.beginPreview(nowMs = 100L)

    assertEquals(IslandServiceMode.PREVIEW_ONLY, coordinator.mode)
    assertTrue(ticket.stopServiceOnCompletion)
    assertTrue(coordinator.complete(ticket))
    assertEquals(IslandServiceMode.STOPPED, coordinator.mode)
    assertFalse(coordinator.complete(ticket))
  }

  @Test
  fun previewFromRunning_preservesRunningMode() {
    val coordinator = IslandEventCoordinator()
    coordinator.startRunning()

    val ticket = coordinator.beginPreview(nowMs = 100L)

    assertEquals(IslandServiceMode.RUNNING, coordinator.mode)
    assertFalse(ticket.stopServiceOnCompletion)
    assertFalse(coordinator.complete(ticket))
    assertEquals(IslandServiceMode.RUNNING, coordinator.mode)
  }

  @Test
  fun runningEvent_requiresRunningMode() {
    val coordinator = IslandEventCoordinator()

    assertNull(coordinator.beginRunningEvent(nowMs = 100L))

    coordinator.startRunning()
    assertNotNull(coordinator.beginRunningEvent(nowMs = 100L))
  }

  @Test
  fun newerEvent_invalidatesPreviousGeneration() {
    val coordinator = IslandEventCoordinator()
    coordinator.startRunning()
    val first = coordinator.beginRunningEvent(nowMs = 100L)!!
    val second = coordinator.beginPreview(nowMs = 110L)

    assertFalse(coordinator.isValid(first, nowMs = 110L))
    assertTrue(coordinator.isValid(second, nowMs = 110L))
    assertFalse(coordinator.complete(first))
  }

  @Test
  fun expiredEvent_isNotValid() {
    val coordinator = IslandEventCoordinator(eventValidityMs = 50L)
    coordinator.startRunning()
    val ticket = coordinator.beginRunningEvent(nowMs = 100L)!!

    assertTrue(coordinator.isValid(ticket, nowMs = 150L))
    assertFalse(coordinator.isValid(ticket, nowMs = 151L))
    assertFalse(coordinator.isValid(ticket, nowMs = 99L))
  }

  @Test
  fun transientInvalidation_stopsOnlyPreviewOnlyMode() {
    val previewCoordinator = IslandEventCoordinator()
    val preview = previewCoordinator.beginPreview(nowMs = 100L)

    assertTrue(previewCoordinator.invalidateTransientEvent())
    assertEquals(IslandServiceMode.STOPPED, previewCoordinator.mode)
    assertFalse(previewCoordinator.isValid(preview, nowMs = 101L))

    val runningCoordinator = IslandEventCoordinator()
    runningCoordinator.startRunning()
    val charging = runningCoordinator.beginRunningEvent(nowMs = 100L)!!

    assertFalse(runningCoordinator.invalidateTransientEvent())
    assertEquals(IslandServiceMode.RUNNING, runningCoordinator.mode)
    assertFalse(runningCoordinator.isValid(charging, nowMs = 101L))
  }

  @Test
  fun expiredCurrentPreview_canStillCompleteAndStop() {
    val coordinator = IslandEventCoordinator(eventValidityMs = 50L)
    val ticket = coordinator.beginPreview(nowMs = 100L)

    assertFalse(coordinator.isValid(ticket, nowMs = 151L))
    assertTrue(coordinator.complete(ticket))
    assertEquals(IslandServiceMode.STOPPED, coordinator.mode)
  }

  @Test
  fun stop_invalidatesPendingEvent() {
    val coordinator = IslandEventCoordinator()
    val preview = coordinator.beginPreview(nowMs = 100L)

    coordinator.stop()

    assertEquals(IslandServiceMode.STOPPED, coordinator.mode)
    assertFalse(coordinator.isValid(preview, nowMs = 100L))
    assertFalse(coordinator.complete(preview))
  }
}
