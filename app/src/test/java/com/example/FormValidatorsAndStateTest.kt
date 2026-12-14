package com.example

import com.example.authentication.AuthActionOutcome
import com.example.authentication.AuthViewModel
import com.example.core.util.FormValidators
import com.example.core.util.ValidationResult
import com.example.data.ServerCatalogueState
import com.example.domain.model.AccountTier
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.WorldContinent
import com.example.navigation.TjRoute
import com.example.ui.viewmodel.LocationTab
import com.example.ui.viewmodel.TjVpnMainViewModel
import com.example.vpn.StagedVpnTunnelController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FormValidatorsAndStateTest {

  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `login email and password validators reject invalid inputs and accept valid ones`() {
    assertTrue(FormValidators.validateEmail("") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateEmail("not-an-email") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateEmail("user@tjvpn.org") is ValidationResult.Valid)

    assertTrue(FormValidators.validateLoginPassword("") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateLoginPassword("123") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateLoginPassword("secret12") is ValidationResult.Valid)
  }

  @Test
  fun `registration validators enforce username, strong password, and confirmation match`() {
    assertTrue(FormValidators.validateUsername("ab") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateUsername("bad user!") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateUsername("tor_janan") is ValidationResult.Valid)

    assertTrue(FormValidators.validateRegistrationPassword("weakpass") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateRegistrationPassword("alllowercase12") is ValidationResult.Invalid)
    assertTrue(FormValidators.validateRegistrationPassword("StrongPass123") is ValidationResult.Valid)

    assertTrue(
      FormValidators.validatePasswordConfirmation("StrongPass123", "Mismatch123")
        is ValidationResult.Invalid
    )
    assertTrue(
      FormValidators.validatePasswordConfirmation("StrongPass123", "StrongPass123")
        is ValidationResult.Valid
    )
  }

  @Test
  fun `auth viewModel validates login and never fakes backend authentication`() = runTest {
    val vm = AuthViewModel()
    vm.updateLoginEmail("invalid")
    vm.updateLoginPassword("")
    vm.submitLogin()
    assertTrue(vm.uiState.value.outcome is AuthActionOutcome.ValidationError)
    assertNotNull(vm.uiState.value.loginEmailError)
    assertNotNull(vm.uiState.value.loginPasswordError)
    assertNull(vm.currentSession.value)

    vm.updateLoginEmail("tor@tjvpn.org")
    vm.updateLoginPassword("ValidPass123")
    vm.submitLogin()
    advanceUntilIdle()
    assertTrue(vm.uiState.value.outcome is AuthActionOutcome.BackendUnavailable)
    assertNull(vm.currentSession.value)
  }

  @Test
  fun `auth viewModel validates registration and creates honest guest preview session`() = runTest {
    val vm = AuthViewModel()
    vm.updateRegisterUsername("x")
    vm.updateRegisterEmail("bad")
    vm.updateRegisterPassword("short")
    vm.updateRegisterConfirmPassword("diff")
    vm.submitRegistration()
    assertTrue(vm.uiState.value.outcome is AuthActionOutcome.ValidationError)
    assertNotNull(vm.uiState.value.registerUsernameError)
    assertNotNull(vm.uiState.value.registerEmailError)
    assertNotNull(vm.uiState.value.registerPasswordError)
    assertNotNull(vm.uiState.value.registerConfirmError)

    var entered = false
    vm.enterGuestPreview { entered = true }
    advanceUntilIdle()
    assertTrue(entered)
    assertEquals(AccountTier.GUEST, vm.currentSession.value?.tier)
    assertTrue(vm.currentSession.value?.isGuest == true)

    vm.signOut {}
    advanceUntilIdle()
    assertNull(vm.currentSession.value)
  }

  @Test
  fun `staged vpn controller never simulates connected state`() = runTest {
    val controller = StagedVpnTunnelController()
    assertEquals(VpnConnectionState.Disconnected, controller.connectionState.value)

    val message = controller.requestStagedConnect()
    assertEquals("VPN engine not yet connected — coming in Milestone 5", message)
    assertTrue(controller.connectionState.value is VpnConnectionState.Error)
    assertFalse(controller.connectionState.value is VpnConnectionState.Connected)
  }

  @Test
  fun `main viewModel updates filters and maintains honest unconfigured server state`() = runTest {
    val vm = TjVpnMainViewModel()
    assertTrue(vm.catalogueState.value is ServerCatalogueState.BackendUnconfigured)

    vm.selectContinent(WorldContinent.EUROPE)
    vm.selectLocationTab(LocationTab.FAVORITES)
    vm.updateWireGuardMtu(1380)
    vm.updateWireGuardKeepalive(30)

    assertEquals(WorldContinent.EUROPE, vm.uiState.value.selectedContinent)
    assertEquals(LocationTab.FAVORITES, vm.uiState.value.activeLocationTab)
    assertEquals(1380, vm.uiState.value.wireGuardMtu)
    assertEquals(30, vm.uiState.value.wireGuardKeepaliveSec)

    vm.onConnectTapped()
    advanceUntilIdle()
    assertEquals(
      "VPN engine not yet connected — coming in Milestone 5",
      vm.uiState.value.stagedNotice,
    )
  }

  @Test
  fun `all 20 routes have distinct route strings`() {
    val routes =
      listOf(
        TjRoute.Splash.route,
        TjRoute.Welcome.route,
        TjRoute.AccountSelection.route,
        TjRoute.GuestAccess.route,
        TjRoute.Login.route,
        TjRoute.Registration.route,
        TjRoute.ForgotPassword.route,
        TjRoute.EmailVerification.route,
        TjRoute.Dashboard.route,
        TjRoute.WorldMap.route,
        TjRoute.CountrySelection.route,
        TjRoute.CityAndServerSelection.route,
        TjRoute.SecurityCenter.route,
        TjRoute.VpnProtocolSettings.route,
        TjRoute.SpeedTest.route,
        TjRoute.NetworkDiagnostics.route,
        TjRoute.UserProfile.route,
        TjRoute.SubscriptionPlans.route,
        TjRoute.DeviceManagement.route,
        TjRoute.SettingsAndHelp.route,
      )
    assertEquals(20, routes.toSet().size)
  }
}
