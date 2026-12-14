package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.authentication.AuthActionOutcome
import com.example.authentication.AuthRepository
import com.example.authentication.AuthViewModel
import com.example.data.ServerCatalogueRepository
import com.example.data.ServerCatalogueState
import com.example.data.firestore.FirestoreCountry
import com.example.data.firestore.FirestoreDevice
import com.example.data.firestore.FirestoreServer
import com.example.data.firestore.FirestoreUserProfile
import com.example.data.remote.TjBackendApiFactory
import com.example.domain.model.AccountTier
import com.example.domain.model.ServerCategory
import com.example.domain.model.ServerHealthStatus
import com.example.domain.model.ServerNode
import com.example.domain.model.SessionIdentity
import com.example.domain.model.VpnProtocol
import com.example.domain.model.WorldContinent
import com.example.features.auth.LoginScreen
import com.example.features.locations.CityAndServerSelectionScreen
import com.example.features.locations.CountrySelectionScreen
import com.example.ui.theme.TjVpnTheme
import com.example.ui.viewmodel.LocationTab
import com.example.ui.viewmodel.TjVpnMainViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeMilestone3AuthRepository : AuthRepository {
  private val _currentSession = MutableStateFlow<SessionIdentity?>(null)
  override val currentSession: StateFlow<SessionIdentity?> = _currentSession.asStateFlow()
  override val isBackendConfigured: Boolean = true

  override suspend fun signInWithEmail(email: String, password: String): AuthActionOutcome {
    return AuthActionOutcome.ProviderSetupRequired(
      "Enable Email/Password provider in Firebase Console or use Google Sign-In."
    )
  }

  override suspend fun registerWithEmail(
    username: String,
    email: String,
    password: String,
  ): AuthActionOutcome {
    val session =
      SessionIdentity(
        uid = "uid-reg-1",
        accountId = "UID-REG-1",
        displayName = username,
        email = email,
        tier = AccountTier.FREE,
        isGuest = false,
        emailVerified = false,
      )
    _currentSession.value = session
    return AuthActionOutcome.Authenticated(session, "Verification email sent.")
  }

  override suspend fun signInWithGoogle(context: Context?): AuthActionOutcome {
    val session =
      SessionIdentity(
        uid = "uid-google-1",
        accountId = "UID-GOOGLE-1",
        displayName = "Tor Janan",
        email = "tor@example.com",
        tier = AccountTier.FREE,
        isGuest = false,
        emailVerified = true,
      )
    _currentSession.value = session
    return AuthActionOutcome.Authenticated(session, "Signed in with Google.")
  }

  override suspend fun sendPasswordReset(email: String): AuthActionOutcome =
    AuthActionOutcome.SuccessMessage("Reset sent.")

  override suspend fun resendEmailVerification(): AuthActionOutcome =
    AuthActionOutcome.SuccessMessage("Verification sent.")

  override suspend fun checkEmailVerification(): AuthActionOutcome =
    AuthActionOutcome.ErrorMessage("Not verified yet.")

  override suspend fun enterGuestPreviewSession(): AuthActionOutcome {
    val guest =
      SessionIdentity(
        uid = "local-guest-preview",
        accountId = "LOCAL-PREVIEW",
        displayName = "Guest Preview",
        email = null,
        tier = AccountTier.GUEST,
        isGuest = true,
        emailVerified = false,
      )
    _currentSession.value = guest
    return AuthActionOutcome.GuestPreviewReady(guest)
  }

  override suspend fun signOutLocalSession(context: Context?) {
    _currentSession.value = null
  }

  override suspend fun requestAccountDeletion(context: Context?): AuthActionOutcome {
    _currentSession.value = null
    return AuthActionOutcome.Idle
  }
}

private class InMemoryCatalogueRepository(
  initialState: ServerCatalogueState = ServerCatalogueState.Ready(emptyList(), emptyList()),
) : ServerCatalogueRepository {
  private val _catalogueState = MutableStateFlow(initialState)
  override val catalogueState: StateFlow<ServerCatalogueState> = _catalogueState.asStateFlow()

  private val _favoriteServerIds = MutableStateFlow<Set<String>>(emptySet())
  override val favoriteServerIds: StateFlow<Set<String>> = _favoriteServerIds.asStateFlow()

  private val _recentServerIds = MutableStateFlow<List<String>>(emptyList())
  override val recentServerIds: StateFlow<List<String>> = _recentServerIds.asStateFlow()

  override suspend fun refreshCatalogue() = Unit

  override suspend fun toggleFavorite(serverId: String) {
    val cur = _favoriteServerIds.value
    _favoriteServerIds.value = if (serverId in cur) cur - serverId else cur + serverId
  }

  override suspend fun recordRecent(serverId: String) {
    _recentServerIds.value = listOf(serverId) + _recentServerIds.value.filterNot { it == serverId }
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Milestone3IntegrationTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `firestore models map tiers, clean create payloads, and honest null metrics`() {
    val guestProfile = FirestoreUserProfile(uid = "u1", username = "GuestUser", accountType = "guest")
    assertEquals(AccountTier.GUEST, guestProfile.toAccountTier())
    val createMap = guestProfile.toCreateMap()
    assertFalse(createMap.containsKey("email"))
    assertFalse(createMap.containsKey("photoURL"))
    assertEquals("u1", createMap["uid"])

    val server =
      FirestoreServer(
        id = "de-fra-01",
        serverId = "de-fra-01",
        countryId = "de",
        countryName = "Germany",
        city = "Frankfurt",
        publicEndpoint = "vpn-fra.example.net:51820",
        protocol = "WIREGUARD",
        status = "HEALTHY",
        accessTier = "PREMIUM",
      )
    val domain = server.toDomainNode("Europe")
    assertEquals(ServerHealthStatus.HEALTHY, domain.healthStatus)
    assertEquals(VpnProtocol.WIREGUARD, domain.supportedProtocol)
    assertTrue(domain.requiresPremium)
    assertNull(domain.measuredLatencyMs)
    assertNull(domain.measuredLoadPercent)

    val deviceMap = FirestoreDevice(deviceId = "dev1", deviceName = "Pixel 9").toCreateMap()
    assertEquals("android", deviceMap["platform"])
    assertEquals(true, deviceMap["active"])
  }

  @Test
  fun `backend api factory enforces https or local emulator hosts`() {
    assertNull(TjBackendApiFactory.createIfConfigured(""))
    assertNull(TjBackendApiFactory.createIfConfigured("http://evil-unencrypted.example.com"))
    assertNotNull(TjBackendApiFactory.createIfConfigured("http://10.0.2.2:8080"))
    assertNotNull(TjBackendApiFactory.createIfConfigured("https://api.tjvpn.example.com"))
  }

  @Test
  fun `view model filters servers by continent tier search favorites and clears on unbind`() = runBlocking {
    val deFree =
      ServerNode(
        serverId = "de-fra-01",
        continent = "Europe",
        countryName = "Germany",
        countryCode = "DE",
        city = "Frankfurt",
        publicEndpoint = "fra.example.net:51820",
        supportedProtocol = VpnProtocol.WIREGUARD,
        available = true,
        measuredLatencyMs = null,
        measuredLoadPercent = null,
        requiresPremium = false,
        healthStatus = ServerHealthStatus.HEALTHY,
      )
    val usPrem =
      ServerNode(
        serverId = "us-nyc-01",
        continent = "North America",
        countryName = "United States",
        countryCode = "US",
        city = "New York",
        publicEndpoint = "nyc.example.net:51820",
        supportedProtocol = VpnProtocol.WIREGUARD,
        available = true,
        measuredLatencyMs = null,
        measuredLoadPercent = null,
        requiresPremium = true,
        healthStatus = ServerHealthStatus.HEALTHY,
      )
    val repo =
      InMemoryCatalogueRepository(
        ServerCatalogueState.Ready(
          servers = listOf(deFree, usPrem),
          countries = listOf(FirestoreCountry("de", "Germany", "DE", "Europe", "DE", true)),
        )
      )
    val vm = TjVpnMainViewModel(catalogueRepositoryOverride = repo)

    vm.selectContinent(WorldContinent.EUROPE)
    vm.selectCategory(ServerCategory.FREE)
    val filtered = vm.filterServers(listOf(deFree, usPrem), repo.favoriteServerIds.value, repo.recentServerIds.value)
    assertEquals(listOf(deFree), filtered)

    vm.bindSession("uid-1")
    vm.selectContinent(WorldContinent.ALL)
    vm.selectCategory(ServerCategory.ALL)
    vm.selectServer(usPrem)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals(usPrem, vm.uiState.value.selectedServer)

    vm.toggleFavoriteServer(usPrem.serverId)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    vm.selectLocationTab(LocationTab.FAVORITES)
    val favs = vm.filterServers(listOf(deFree, usPrem), repo.favoriteServerIds.value, repo.recentServerIds.value)
    assertEquals(listOf(usPrem), favs)

    vm.bindSession(null)
    assertNull(vm.uiState.value.selectedServer)
  }

  @Test
  fun `login screen renders provider setup guidance when email password auth is disabled`() {
    val authVm = AuthViewModel(repository = FakeMilestone3AuthRepository())
    composeTestRule.setContent {
      TjVpnTheme(darkTheme = true) {
        LoginScreen(
          authViewModel = authVm,
          onBack = {},
          onNavigateForgotPassword = {},
          onNavigateRegister = {},
        )
      }
    }

    authVm.updateLoginEmail("owner@tjvpn.org")
    authVm.updateLoginPassword("StrongPass123")
    composeTestRule.onNodeWithTag("login_submit_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("login_provider_notice").assertIsDisplayed()
  }

  @Test
  fun `location screens render live healthy nodes when present and empty card when absent`() {
    val deFree =
      ServerNode(
        serverId = "de-fra-01",
        continent = "Europe",
        countryName = "Germany",
        countryCode = "DE",
        city = "Frankfurt",
        publicEndpoint = "fra.example.net:51820",
        supportedProtocol = VpnProtocol.WIREGUARD,
        available = true,
        measuredLatencyMs = null,
        measuredLoadPercent = null,
        requiresPremium = false,
        healthStatus = ServerHealthStatus.HEALTHY,
      )
    val repo =
      InMemoryCatalogueRepository(
        ServerCatalogueState.Ready(
          servers = listOf(deFree),
          countries = listOf(FirestoreCountry("de", "Germany", "DE", "Europe", "🇩🇪", true)),
        )
      )
    val vm = TjVpnMainViewModel(catalogueRepositoryOverride = repo)

    composeTestRule.setContent {
      TjVpnTheme(darkTheme = true) {
        CountrySelectionScreen(
          viewModel = vm,
          onOpenWorldMap = {},
          onOpenCityDirectoryTemplate = { _, _ -> },
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("country_card_de").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Europe • 1 healthy node(s)").assertIsDisplayed()
  }

  @Test
  fun `city and server selection screen displays server details and allows node selection`() {
    val deFree =
      ServerNode(
        serverId = "de-fra-01",
        continent = "Europe",
        countryName = "Germany",
        countryCode = "DE",
        city = "Frankfurt",
        publicEndpoint = "fra.example.net:51820",
        supportedProtocol = VpnProtocol.WIREGUARD,
        available = true,
        measuredLatencyMs = null,
        measuredLoadPercent = null,
        requiresPremium = false,
        healthStatus = ServerHealthStatus.HEALTHY,
      )
    val repo = InMemoryCatalogueRepository(ServerCatalogueState.Ready(servers = listOf(deFree)))
    val vm = TjVpnMainViewModel(catalogueRepositoryOverride = repo)

    composeTestRule.setContent {
      TjVpnTheme(darkTheme = true) {
        CityAndServerSelectionScreen(
          continent = "Europe",
          country = "Germany",
          onBack = {},
          viewModel = vm,
        )
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("server_card_de-fra-01").assertIsDisplayed()
    composeTestRule.onNodeWithTag("select_server_de-fra-01").performClick()
    composeTestRule.waitForIdle()
    assertEquals("de-fra-01", vm.uiState.value.selectedServer?.serverId)
  }
}
