package com.example.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.example.authentication.AuthViewModel
import com.example.features.auth.EmailVerificationScreen
import com.example.features.auth.ForgotPasswordScreen
import com.example.features.auth.GuestAccessScreen
import com.example.features.auth.LoginScreen
import com.example.features.auth.RegistrationScreen
import com.example.features.dashboard.MainVpnDashboardScreen
import com.example.features.diagnostics.NetworkDiagnosticsScreen
import com.example.features.diagnostics.SpeedTestScreen
import com.example.features.locations.CityAndServerSelectionScreen
import com.example.features.locations.CountrySelectionScreen
import com.example.features.locations.GlobalWorldMapScreen
import com.example.features.onboarding.AccountSelectionScreen
import com.example.features.onboarding.SplashScreen
import com.example.features.onboarding.WelcomeScreen
import com.example.features.profile.DeviceManagementScreen
import com.example.features.profile.SettingsAndHelpScreen
import com.example.features.profile.SubscriptionPlansScreen
import com.example.features.profile.UserProfileScreen
import com.example.features.security.SecurityCenterScreen
import com.example.features.security.VpnProtocolSettingsScreen
import com.example.ui.components.TjBottomNavigationBar
import com.example.ui.viewmodel.TjVpnMainViewModel

@Composable
fun TjVpnAppShell(
  isDarkTheme: Boolean,
  onToggleTheme: (Boolean) -> Unit,
  notificationsEnabled: Boolean,
  onToggleNotifications: (Boolean) -> Unit,
  startDestination: String = TjRoute.Splash.route,
  navController: NavHostController = rememberNavController(),
  authViewModel: AuthViewModel = viewModel(),
  mainViewModel: TjVpnMainViewModel = viewModel(),
) {
  val session by authViewModel.currentSession.collectAsStateWithLifecycle()
  LaunchedEffect(session?.uid) {
    mainViewModel.bindSession(session?.uid)
  }

  val navigateToDashboardOnAuth: () -> Unit = {
    authViewModel.clearOutcome()
    navController.navigate(TjRoute.Dashboard.route) {
      popUpTo(TjRoute.Welcome.route) { inclusive = false }
      launchSingleTop = true
    }
  }

  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route
  val showBottomBar = currentRoute in TjNavigationConfig.primaryBottomRoutes

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
    bottomBar = {
      if (showBottomBar) {
        TjBottomNavigationBar(
          currentRoute = currentRoute,
          onNavigateTab = { targetRoute ->
            navController.navigate(targetRoute) {
              popUpTo(navController.graph.findStartDestination().id) { saveState = true }
              launchSingleTop = true
              restoreState = true
            }
          },
        )
      }
    },
  ) { innerPadding ->
    NavHost(
      navController = navController,
      startDestination = startDestination,
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      enterTransition = { fadeIn() },
      exitTransition = { fadeOut() },
    ) {
      // 1. Splash
      composable(TjRoute.Splash.route) {
        SplashScreen(
          onFinished = {
            val target =
              if (authViewModel.currentSession.value != null) TjRoute.Dashboard.route
              else TjRoute.Welcome.route
            navController.navigate(target) {
              popUpTo(TjRoute.Splash.route) { inclusive = true }
            }
          }
        )
      }

      // 2. Welcome
      composable(TjRoute.Welcome.route) {
        WelcomeScreen(
          onGetStarted = { navController.navigate(TjRoute.AccountSelection.route) },
          onExploreGuest = { navController.navigate(TjRoute.GuestAccess.route) },
        )
      }

      // 3. Account Selection
      composable(TjRoute.AccountSelection.route) {
        AccountSelectionScreen(
          authViewModel = authViewModel,
          onBack = { navController.popBackStack() },
          onNavigateLogin = { navController.navigate(TjRoute.Login.route) },
          onNavigateRegister = { navController.navigate(TjRoute.Registration.route) },
          onNavigateGuest = { navController.navigate(TjRoute.GuestAccess.route) },
          onAuthenticated = navigateToDashboardOnAuth,
        )
      }

      // 4. Guest Access
      composable(TjRoute.GuestAccess.route) {
        GuestAccessScreen(
          authViewModel = authViewModel,
          onBack = { navController.popBackStack() },
          onEnterDashboardPreview = {
            navController.navigate(TjRoute.Dashboard.route) {
              popUpTo(TjRoute.Welcome.route) { inclusive = false }
              launchSingleTop = true
            }
          },
          onNavigateLogin = { navController.navigate(TjRoute.Login.route) },
          onAuthenticated = navigateToDashboardOnAuth,
        )
      }

      // 5. Login
      composable(TjRoute.Login.route) {
        LoginScreen(
          authViewModel = authViewModel,
          onBack = { navController.popBackStack() },
          onNavigateForgotPassword = { navController.navigate(TjRoute.ForgotPassword.route) },
          onNavigateRegister = { navController.navigate(TjRoute.Registration.route) },
          onAuthenticated = navigateToDashboardOnAuth,
        )
      }

      // 6. Registration
      composable(TjRoute.Registration.route) {
        RegistrationScreen(
          authViewModel = authViewModel,
          onBack = { navController.popBackStack() },
          onNavigateLogin = { navController.navigate(TjRoute.Login.route) },
          onNavigateEmailVerification = { navController.navigate(TjRoute.EmailVerification.route) },
          onAuthenticated = navigateToDashboardOnAuth,
        )
      }

      // 7. Forgot Password
      composable(TjRoute.ForgotPassword.route) {
        ForgotPasswordScreen(
          authViewModel = authViewModel,
          onBack = { navController.popBackStack() },
        )
      }

      // 8. Email Verification
      composable(TjRoute.EmailVerification.route) {
        EmailVerificationScreen(
          authViewModel = authViewModel,
          onBack = { navController.popBackStack() },
          onContinuePreview = {
            navController.navigate(TjRoute.Dashboard.route) { launchSingleTop = true }
          },
        )
      }

      // 9. Main VPN Dashboard (Home Tab)
      composable(
        route = TjRoute.Dashboard.route,
        deepLinks = listOf(navDeepLink { uriPattern = "${TjNavigationConfig.DEEP_LINK_SCHEME}dashboard" }),
      ) {
        MainVpnDashboardScreen(
          viewModel = mainViewModel,
          isDarkTheme = isDarkTheme,
          onToggleTheme = { onToggleTheme(!isDarkTheme) },
          onOpenLocations = { navController.navigate(TjRoute.CountrySelection.route) },
          onOpenWorldMap = { navController.navigate(TjRoute.WorldMap.route) },
          onOpenSecurity = { navController.navigate(TjRoute.SecurityCenter.route) },
          onOpenProfile = { navController.navigate(TjRoute.UserProfile.route) },
          onOpenSettings = { navController.navigate(TjRoute.SettingsAndHelp.route) },
        )
      }

      // 10. Global World Map
      composable(TjRoute.WorldMap.route) {
        GlobalWorldMapScreen(
          viewModel = mainViewModel,
          onBack = { navController.popBackStack() },
          onOpenContinentCountries = { continent ->
            mainViewModel.selectContinent(continent)
            navController.navigate(TjRoute.CountrySelection.route) { launchSingleTop = true }
          },
        )
      }

      // 11. Country Selection (Locations Tab)
      composable(
        route = TjRoute.CountrySelection.route,
        deepLinks = listOf(navDeepLink { uriPattern = "${TjNavigationConfig.DEEP_LINK_SCHEME}locations" }),
      ) {
        CountrySelectionScreen(
          viewModel = mainViewModel,
          onOpenWorldMap = { navController.navigate(TjRoute.WorldMap.route) },
          onOpenCityDirectoryTemplate = { continent, country ->
            navController.navigate(TjRoute.CityAndServerSelection.build(continent, country))
          },
        )
      }

      // 12. City and Server Selection
      composable(
        route = TjRoute.CityAndServerSelection.route,
        arguments =
          listOf(
            navArgument("continent") { type = NavType.StringType },
            navArgument("country") { type = NavType.StringType },
          ),
      ) { entry ->
        val continent = entry.arguments?.getString("continent") ?: "All"
        val country = entry.arguments?.getString("country") ?: "Unprovisioned"
        CityAndServerSelectionScreen(
          continent = continent,
          country = country,
          onBack = { navController.popBackStack() },
          viewModel = mainViewModel,
        )
      }

      // 13. Security Center (Security Tab)
      composable(
        route = TjRoute.SecurityCenter.route,
        deepLinks = listOf(navDeepLink { uriPattern = "${TjNavigationConfig.DEEP_LINK_SCHEME}security" }),
      ) {
        SecurityCenterScreen(
          viewModel = mainViewModel,
          onOpenProtocolSettings = { navController.navigate(TjRoute.VpnProtocolSettings.route) },
        )
      }

      // 14. VPN Protocol Settings
      composable(TjRoute.VpnProtocolSettings.route) {
        VpnProtocolSettingsScreen(
          viewModel = mainViewModel,
          onBack = { navController.popBackStack() },
        )
      }

      // 15. Speed Test Interface (Statistics Tab)
      composable(
        route = TjRoute.SpeedTest.route,
        deepLinks = listOf(navDeepLink { uriPattern = "${TjNavigationConfig.DEEP_LINK_SCHEME}statistics" }),
      ) {
        SpeedTestScreen(
          viewModel = mainViewModel,
          onOpenDiagnostics = { navController.navigate(TjRoute.NetworkDiagnostics.route) },
        )
      }

      // 16. Network Diagnostics
      composable(TjRoute.NetworkDiagnostics.route) {
        NetworkDiagnosticsScreen(
          viewModel = mainViewModel,
          onBack = { navController.popBackStack() },
        )
      }

      // 17. User Profile (Profile Tab)
      composable(
        route = TjRoute.UserProfile.route,
        deepLinks = listOf(navDeepLink { uriPattern = "${TjNavigationConfig.DEEP_LINK_SCHEME}profile" }),
      ) {
        UserProfileScreen(
          authViewModel = authViewModel,
          onOpenAccountSelection = { navController.navigate(TjRoute.AccountSelection.route) },
          onOpenSubscriptions = { navController.navigate(TjRoute.SubscriptionPlans.route) },
          onOpenDevices = { navController.navigate(TjRoute.DeviceManagement.route) },
          onOpenSettingsAndHelp = { navController.navigate(TjRoute.SettingsAndHelp.route) },
          onLoggedOut = {
            navController.navigate(TjRoute.Welcome.route) {
              popUpTo(0) { inclusive = true }
            }
          },
          mainViewModel = mainViewModel,
        )
      }

      // 18. Subscription Plans
      composable(TjRoute.SubscriptionPlans.route) {
        SubscriptionPlansScreen(
          viewModel = mainViewModel,
          onBack = { navController.popBackStack() },
        )
      }

      // 19. Device Management
      composable(TjRoute.DeviceManagement.route) {
        DeviceManagementScreen(
          viewModel = mainViewModel,
          onBack = { navController.popBackStack() },
        )
      }

      // 20. Settings and Help Center
      composable(TjRoute.SettingsAndHelp.route) {
        SettingsAndHelpScreen(
          viewModel = mainViewModel,
          isDarkTheme = isDarkTheme,
          onToggleTheme = onToggleTheme,
          notificationsEnabled = notificationsEnabled,
          onToggleNotifications = onToggleNotifications,
          onBack = { navController.popBackStack() },
        )
      }
    }
  }
}
