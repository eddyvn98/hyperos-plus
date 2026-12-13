package com.hyperosplus.app.service

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IslandForegroundServiceTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val serviceComponent = ComponentName(context, IslandForegroundService::class.java)

  @Before
  fun setUp() {
    stopAndWait()
  }

  @After
  fun tearDown() {
    stopAndWait()
  }

  @Test
  fun previewFromStopped_stopsTemporaryService() = runBlocking {
    IslandForegroundService.preview(context)

    awaitMode(IslandServiceMode.PREVIEW_ONLY)
    awaitMode(IslandServiceMode.STOPPED, timeoutMs = 8_000L)
    awaitServiceDestroyed()
  }

  @Test
  fun previewFromRunning_preservesService() = runBlocking {
    IslandForegroundService.start(context)
    awaitMode(IslandServiceMode.RUNNING)

    IslandForegroundService.preview(context)
    delay(5_000L)

    assertEquals(IslandServiceMode.RUNNING, IslandForegroundService.serviceMode.value)
  }

  @Test
  fun startNearPreviewCompletion_preservesNewStartRequest() = runBlocking {
    listOf(3_150L, 3_300L, 3_450L).forEach { startDelayMs ->
      IslandForegroundService.preview(context)
      awaitMode(IslandServiceMode.PREVIEW_ONLY)

      delay(startDelayMs)
      IslandForegroundService.start(context)
      delay(500L)

      assertEquals(
        "Start at ${startDelayMs}ms must survive preview completion",
        IslandServiceMode.RUNNING,
        IslandForegroundService.serviceMode.value,
      )
      stopAndWait()
    }
  }

  private fun stopAndWait() = runBlocking {
    if (IslandForegroundService.serviceMode.value != IslandServiceMode.STOPPED) {
      IslandForegroundService.stop(context)
      awaitMode(IslandServiceMode.STOPPED)
    }
    awaitServiceDestroyed()
  }

  private suspend fun awaitMode(mode: IslandServiceMode, timeoutMs: Long = 5_000L) {
    withTimeout(timeoutMs) {
      IslandForegroundService.serviceMode.first { it == mode }
    }
  }

  private suspend fun awaitServiceDestroyed() {
    withTimeout(5_000L) {
      while (isServiceRunning()) delay(50L)
    }
  }

  @Suppress("DEPRECATION")
  private fun isServiceRunning(): Boolean =
    context.getSystemService(ActivityManager::class.java)
      .getRunningServices(100)
      .any { it.service == serviceComponent }
}
