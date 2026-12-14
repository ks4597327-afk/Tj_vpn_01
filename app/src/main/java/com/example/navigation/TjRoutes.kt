package com.example.navigation

object TjNavigationConfig {
  const val DEEP_LINK_SCHEME = "tjvpn://app/"

  val primaryBottomRoutes: Set<String> =
    setOf(
      TjRoute.Dashboard.route,
      TjRoute.CountrySelection.route,
      TjRoute.SecurityCenter.route,
      TjRoute.SpeedTest.route,
      TjRoute.UserProfile.route,
    )
}

sealed class TjRoute(val route: String, val title: String, val screenNumber: Int) {
  data object Splash : TjRoute("splash", "Splash", 1)

  data object Welcome : TjRoute("welcome", "Welcome", 2)

  data object AccountSelection : TjRoute("account_selection", "Account Selection", 3)

  data object GuestAccess : TjRoute("guest_access", "Guest Access", 4)

  data object Login : TjRoute("login", "Sign In", 5)

  data object Registration : TjRoute("registration", "Create Account", 6)

  data object ForgotPassword : TjRoute("forgot_password", "Forgot Password", 7)

  data object EmailVerification : TjRoute("email_verification", "Email Verification", 8)

  data object Dashboard : TjRoute("dashboard", "Home", 9)

  data object WorldMap : TjRoute("world_map", "Global World Map", 10)

  data object CountrySelection : TjRoute("country_selection", "Locations", 11)

  data object CityAndServerSelection :
    TjRoute("city_server_selection/{continent}/{country}", "Cities & Servers", 12) {
    fun build(continent: String, country: String): String =
      "city_server_selection/$continent/$country"
  }

  data object SecurityCenter : TjRoute("security_center", "Security", 13)

  data object VpnProtocolSettings : TjRoute("protocol_settings", "Protocol Settings", 14)

  data object SpeedTest : TjRoute("speed_test", "Statistics", 15)

  data object NetworkDiagnostics : TjRoute("network_diagnostics", "Network Diagnostics", 16)

  data object UserProfile : TjRoute("user_profile", "Profile", 17)

  data object SubscriptionPlans : TjRoute("subscription_plans", "Subscription Plans", 18)

  data object DeviceManagement : TjRoute("device_management", "Device Management", 19)

  data object SettingsAndHelp : TjRoute("settings_help", "Settings & Help", 20)
}
