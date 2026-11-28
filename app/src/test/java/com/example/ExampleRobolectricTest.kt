package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
  fun `dashboard renders and navigation tabs switch screens`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dashboard_start_stop_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dashboard_emergency_stop_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_$ROUTE_CURSOR").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("cursor_size_slider").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_$ROUTE_CALIBRATION").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("calibration_trackpad_surface").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_$ROUTE_PROFILES").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_profile_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_$ROUTE_PERMISSIONS").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("perm_overlay_button").assertIsDisplayed()
  }
}
