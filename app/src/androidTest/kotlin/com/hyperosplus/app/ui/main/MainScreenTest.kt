package com.hyperosplus.app.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.hyperosplus.app.core.IslandPosition
import com.hyperosplus.app.core.IslandSettings
import com.hyperosplus.app.ui.theme.HyperOSPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** UI tests for the permission-independent HyperIsland settings content. */
class MainScreenTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun defaultContent_displaysSettingsAndAllDimensionSliders() {
    setMainScreenContent()

    composeTestRule.onNodeWithText("HyperIsland").assertExists()
    composeTestRule.onNodeWithText("Display over other apps").assertExists()
    composeTestRule.onNodeWithText("Notifications").assertExists()
    composeTestRule.onNodeWithText("Charging animation").assertExists()
    composeTestRule.onNodeWithText("Camera area").assertExists()
    composeTestRule.onNodeWithText("Below status bar").assertExists()
    composeTestRule.onNodeWithText("Width").assertExists()
    composeTestRule.onNodeWithText("160 dp").assertExists()
    composeTestRule.onNodeWithText("Height").assertExists()
    composeTestRule.onNodeWithText("32 dp").assertExists()
    composeTestRule.onNodeWithText("Vertical offset").assertExists()
    composeTestRule.onNodeWithText("4 dp").assertExists()
    composeTestRule.onNodeWithText("Reset defaults").assertExists()
    composeTestRule.onAllNodes(
      SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress),
    ).assertCountEquals(3)
  }

  @Test
  fun widthSlider_dragUpdatesDisplayedValueAndCommitsOnlyOnce() {
    val widthWrites = mutableListOf<Int>()
    setMainScreenContent(onWidthChange = { widthWrites += it })

    composeTestRule.onAllNodes(
      SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress),
    )[0].performScrollTo().performTouchInput {
      down(center)
      moveTo(centerRight)
      moveTo(center)
      up()
    }

    assertEquals(1, widthWrites.size)
    composeTestRule.onNodeWithText("${widthWrites.single()} dp").assertExists()
  }

  @Test
  fun missingPermissions_showGrantActionsAndDisableIslandControls() {
    var overlayRequests = 0
    var notificationRequests = 0
    setMainScreenContent(
      onGrantOverlay = { overlayRequests++ },
      onGrantNotifications = { notificationRequests++ },
    )

    composeTestRule.onNodeWithText("Start island").assertIsNotEnabled()
    composeTestRule.onNodeWithText("Stop island").assertIsNotEnabled()
    composeTestRule.onNodeWithText("Test preview").assertIsNotEnabled()
    composeTestRule.onNodeWithText("Grant overlay").performScrollTo().performClick()
    composeTestRule.onNodeWithText("Grant notifications").performScrollTo().performClick()

    assertEquals(1, overlayRequests)
    assertEquals(1, notificationRequests)
  }

  @Test
  fun grantedPermissions_allowStartAndTestPreview() {
    var starts = 0
    var previews = 0
    setMainScreenContent(
      hasOverlayPermission = true,
      hasNotificationsPermission = true,
      onStart = { starts++ },
      onPreview = { previews++ },
    )

    composeTestRule.onNodeWithText("Stop island").assertIsNotEnabled()
    composeTestRule.onNodeWithText("Start island").assertIsEnabled().performScrollTo().performClick()
    composeTestRule.onNodeWithText("Test preview").assertIsEnabled().performScrollTo().performClick()

    assertEquals(1, starts)
    assertEquals(1, previews)
  }

  @Test
  fun previewingIsland_allowsStartAndStop() {
    var starts = 0
    var stops = 0
    setMainScreenContent(
      hasOverlayPermission = true,
      hasNotificationsPermission = true,
      isPreviewing = true,
      onStart = { starts++ },
      onStop = { stops++ },
    )

    composeTestRule.onNodeWithText("Previewing").assertExists()
    composeTestRule.onNodeWithText("Start island").assertIsEnabled().performClick()
    composeTestRule.onNodeWithText("Stop island").assertIsEnabled().performClick()

    assertEquals(1, starts)
    assertEquals(1, stops)
  }

  @Test
  fun runningIsland_disablesStartAndAllowsStop() {
    var stops = 0
    setMainScreenContent(
      hasOverlayPermission = true,
      hasNotificationsPermission = true,
      isRunning = true,
      onStop = { stops++ },
    )

    composeTestRule.onNodeWithText("Running").assertExists()
    composeTestRule.onNodeWithText("Start island").assertIsNotEnabled()
    composeTestRule.onNodeWithText("Stop island").assertIsEnabled().performScrollTo().performClick()

    assertEquals(1, stops)
  }

  @Test
  fun appearanceControls_emitPositionAndChargingChanges() {
    var selectedPosition: IslandPosition? = null
    var chargingAnimation: Boolean? = null
    setMainScreenContent(
      onPositionChange = { selectedPosition = it },
      onChargingAnimationChange = { chargingAnimation = it },
    )

    composeTestRule.onNodeWithText("Below status bar").performScrollTo().performClick()
    composeTestRule.onNode(
      SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
    ).performScrollTo().performClick()

    assertEquals(IslandPosition.BELOW_STATUS_BAR, selectedPosition)
    assertEquals(false, chargingAnimation)
  }

  @Test
  fun resetDefaults_invokesResetAction() {
    var resets = 0
    setMainScreenContent(onReset = { resets++ })

    composeTestRule.onNodeWithText("Reset defaults").performScrollTo().performClick()

    assertEquals(1, resets)
  }

  private fun setMainScreenContent(
    settings: IslandSettings = IslandSettings(),
    hasOverlayPermission: Boolean = false,
    hasNotificationsPermission: Boolean = false,
    isRunning: Boolean = false,
    isPreviewing: Boolean = false,
    onGrantOverlay: () -> Unit = {},
    onGrantNotifications: () -> Unit = {},
    onStart: () -> Unit = {},
    onStop: () -> Unit = {},
    onPreview: () -> Unit = {},
    onChargingAnimationChange: (Boolean) -> Unit = {},
    onPositionChange: (IslandPosition) -> Unit = {},
    onWidthChange: (Int) -> Unit = {},
    onReset: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      HyperOSPlusTheme {
        MainScreenContent(
          settings = settings,
          hasOverlayPermission = hasOverlayPermission,
          hasNotificationsPermission = hasNotificationsPermission,
          isRunning = isRunning,
          isPreviewing = isPreviewing,
          onGrantOverlay = onGrantOverlay,
          onGrantNotifications = onGrantNotifications,
          onStart = onStart,
          onStop = onStop,
          onPreview = onPreview,
          onChargingAnimationChange = onChargingAnimationChange,
          onPositionChange = onPositionChange,
          onWidthChange = onWidthChange,
          onReset = onReset,
        )
      }
    }
  }
}
