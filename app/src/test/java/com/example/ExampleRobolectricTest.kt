package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `app name matches Virtual Mouse`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Virtual Mouse", appName)
  }

  @Test
  fun `main mode selector shows errors and settings hosts permissions and modules`() {
    composeTestRule.waitForIdle()

    // Main screen exposes Hand-Controlled Mouse, API Mouse, and Nothing (Off)
    composeTestRule
      .onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("mode_hand_button"))
    composeTestRule.onNodeWithTag("mode_hand_button").assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("mode_api_button"))
    composeTestRule.onNodeWithTag("mode_api_button").assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("mode_nothing_button"))
    composeTestRule.onNodeWithTag("mode_nothing_button").assertIsDisplayed()

    // Selecting API Mouse without Overlay permission surfaces mode error clearly on main screen
    composeTestRule.onNodeWithTag("mode_api_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("error_card_mode_error"))
    composeTestRule.onNodeWithTag("error_card_mode_error").assertIsDisplayed()

    // Selecting Nothing (Off) clears the active mode error
    composeTestRule
      .onNodeWithTag("dashboard_lazy_column")
      .performScrollToNode(hasTestTag("mode_nothing_button"))
    composeTestRule.onNodeWithTag("mode_nothing_button").performClick()
    composeTestRule.waitForIdle()

    // Switch to Settings tab and verify permissions live in Settings
    composeTestRule.onNodeWithTag("nav_$ROUTE_SETTINGS").performClick()
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("perm_overlay_button"))
    composeTestRule.onNodeWithTag("perm_overlay_button").assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("perm_camera_button"))
    composeTestRule.onNodeWithTag("perm_camera_button").assertIsDisplayed()

    // Verify configuration sub-pages open from Settings and return via back button
    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_nav_camera"))
    composeTestRule.onNodeWithTag("settings_nav_camera").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("camera_lazy_column")
      .performScrollToNode(hasTestTag("camera_toggle_button"))
    composeTestRule.onNodeWithTag("camera_toggle_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_back_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_nav_external"))
    composeTestRule.onNodeWithTag("settings_nav_external").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("external_lazy_column")
      .performScrollToNode(hasTestTag("external_server_toggle_button"))
    composeTestRule.onNodeWithTag("external_server_toggle_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_back_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_nav_cursor"))
    composeTestRule.onNodeWithTag("settings_nav_cursor").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("cursor_lazy_column")
      .performScrollToNode(hasTestTag("cursor_size_slider"))
    composeTestRule.onNodeWithTag("cursor_size_slider").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_back_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_nav_calibration"))
    composeTestRule.onNodeWithTag("settings_nav_calibration").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("calibration_lazy_column")
      .performScrollToNode(hasTestTag("calibration_trackpad_surface"))
    composeTestRule.onNodeWithTag("calibration_trackpad_surface").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_back_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_nav_profiles"))
    composeTestRule.onNodeWithTag("settings_nav_profiles").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("profiles_lazy_column")
      .performScrollToNode(hasTestTag("create_profile_button"))
    composeTestRule.onNodeWithTag("create_profile_button").assertIsDisplayed()
  }
}
