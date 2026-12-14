package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.BrandMetadata
import com.example.ui.foundation.FoundationScreen
import com.example.ui.theme.TjVpnTheme
import com.example.vpn.DeviceSecurityInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `app name and brand metadata match TJ VPN`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("TJ VPN", appName)
    assertEquals("TOR JANAN", BrandMetadata.OWNER)
    assertEquals("Your Internet. Your Privacy. Your Freedom.", BrandMetadata.SLOGAN)
  }

  @Test
  fun `device security inspector reads real runtime API level`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val capabilities = DeviceSecurityInspector.inspect(context)
    assertTrue(capabilities.androidApiLevel > 0)
  }

  @Test
  fun `foundation screen renders hero card and theme toggle`() {
    var dark = true
    composeTestRule.setContent {
      TjVpnTheme(darkTheme = dark) {
        FoundationScreen(isDarkTheme = dark, onToggleTheme = { dark = !dark })
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("hero_foundation_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("device_capabilities_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("theme_toggle_button").assertIsDisplayed().performClick()
    assertEquals(false, dark)
  }
}
