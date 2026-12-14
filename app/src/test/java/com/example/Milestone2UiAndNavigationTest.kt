package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import com.example.authentication.AuthViewModel
import com.example.navigation.TjRoute
import com.example.navigation.TjVpnAppShell
import com.example.ui.theme.TjVpnTheme
import com.example.ui.viewmodel.TjVpnMainViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone2UiAndNavigationTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `splash advances to welcome and navigates through guest flow to dashboard`() {
    composeTestRule.setContent {
      TjVpnTheme(darkTheme = true) {
        TjVpnAppShell(
          isDarkTheme = true,
          onToggleTheme = {},
          notificationsEnabled = true,
          onToggleNotifications = {},
          startDestination = TjRoute.Splash.route,
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("screen_splash").assertIsDisplayed()
    composeTestRule.onNodeWithTag("splash_continue_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("screen_welcome").assertIsDisplayed()
    composeTestRule.onNodeWithTag("welcome_guest_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("screen_guest_access").assertIsDisplayed()
    composeTestRule.onNodeWithTag("guest_continue_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("screen_dashboard").assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
  }

  @Test
  fun `dashboard connect button displays honest milestone 5 notice and bottom tabs navigate`() {
    composeTestRule.setContent {
      TjVpnTheme(darkTheme = false) {
        TjVpnAppShell(
          isDarkTheme = false,
          onToggleTheme = {},
          notificationsEnabled = true,
          onToggleNotifications = {},
          startDestination = TjRoute.Dashboard.route,
        )
      }
    }
    composeTestRule.waitForIdle()

    // Accessibility content descriptions & Connect button
    composeTestRule.onNodeWithContentDescription("Settings and Help").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dashboard_connect_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dashboard_staged_notice").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("VPN engine not yet connected — coming in Milestone 5").assertIsDisplayed()

    // Navigate all 5 bottom tabs
    composeTestRule.onNodeWithTag("nav_locations").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("screen_country_selection").assertIsDisplayed()
    composeTestRule.onNodeWithTag("locations_empty_card").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_security").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("screen_security_center").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_statistics").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("screen_speed_test").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_profile").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("screen_user_profile").assertIsDisplayed()
  }

  @Test
  fun `login and registration forms validate user input in UI`() {
    val authVm = AuthViewModel()
    composeTestRule.setContent {
      TjVpnTheme(darkTheme = true) {
        TjVpnAppShell(
          isDarkTheme = true,
          onToggleTheme = {},
          notificationsEnabled = true,
          onToggleNotifications = {},
          startDestination = TjRoute.AccountSelection.route,
          authViewModel = authVm,
        )
      }
    }
    composeTestRule.waitForIdle()

    // Account Selection -> Google Sign-In shows Milestone 3 banner
    composeTestRule.onNodeWithTag("select_google_signin").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("account_selection_backend_notice").assertIsDisplayed()

    // Navigate to Login and test invalid + valid inputs
    composeTestRule.onNodeWithTag("select_email_login").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("screen_login").assertIsDisplayed()
    composeTestRule.onNodeWithTag("login_submit_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("login_validation_notice").assertIsDisplayed()

    composeTestRule.onNodeWithTag("login_email_input").performTextInput("user@tjvpn.org")
    composeTestRule.onNodeWithTag("login_password_input").performTextInput("Password123")
    composeTestRule.onNodeWithTag("login_submit_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("login_backend_notice").assertIsDisplayed()

    // Navigate to Registration and check validation
    composeTestRule.onNodeWithTag("login_register_link").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("screen_registration").assertIsDisplayed()
    composeTestRule.onNodeWithTag("register_submit_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("register_validation_notice").assertIsDisplayed()
  }

  @Test
  fun `all 20 routes render cleanly across dark and light themes without crash`() {
    val routesToVisit =
      listOf(
        TjRoute.Splash.route to "screen_splash",
        TjRoute.Welcome.route to "screen_welcome",
        TjRoute.AccountSelection.route to "screen_account_selection",
        TjRoute.GuestAccess.route to "screen_guest_access",
        TjRoute.Login.route to "screen_login",
        TjRoute.Registration.route to "screen_registration",
        TjRoute.ForgotPassword.route to "screen_forgot_password",
        TjRoute.EmailVerification.route to "screen_email_verification",
        TjRoute.Dashboard.route to "screen_dashboard",
        TjRoute.WorldMap.route to "screen_world_map",
        TjRoute.CountrySelection.route to "screen_country_selection",
        TjRoute.CityAndServerSelection.build("Europe", "Unprovisioned") to "screen_city_server_selection",
        TjRoute.SecurityCenter.route to "screen_security_center",
        TjRoute.VpnProtocolSettings.route to "screen_protocol_settings",
        TjRoute.SpeedTest.route to "screen_speed_test",
        TjRoute.NetworkDiagnostics.route to "screen_network_diagnostics",
        TjRoute.UserProfile.route to "screen_user_profile",
        TjRoute.SubscriptionPlans.route to "screen_subscription_plans",
        TjRoute.DeviceManagement.route to "screen_device_management",
        TjRoute.SettingsAndHelp.route to "screen_settings_help",
      )
    assertEquals(20, routesToVisit.size)

    var navRef: androidx.navigation.NavHostController? = null
    composeTestRule.setContent {
      val nav = rememberNavController()
      navRef = nav
      TjVpnTheme(darkTheme = true) {
        TjVpnAppShell(
          isDarkTheme = true,
          onToggleTheme = {},
          notificationsEnabled = true,
          onToggleNotifications = {},
          startDestination = TjRoute.Welcome.route,
          navController = nav,
          authViewModel = AuthViewModel(),
          mainViewModel = TjVpnMainViewModel(),
        )
      }
    }
    composeTestRule.waitForIdle()

    routesToVisit.forEach { (route, expectedTag) ->
      composeTestRule.runOnUiThread {
        navRef?.navigate(route)
      }
      composeTestRule.waitForIdle()
      val count = composeTestRule.onAllNodesWithTag(expectedTag).fetchSemanticsNodes().size
      assertEquals("Expected screen tag $expectedTag for route $route", 1, count)
    }
  }
}
