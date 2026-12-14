package com.example.ui.viewmodel

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FirestoreServerCatalogueRepository
import com.example.data.ServerCatalogueRepository
import com.example.data.ServerCatalogueState
import com.example.data.UnconfiguredServerCatalogueRepository
import com.example.data.firestore.FirestoreSubscription
import com.example.data.firestore.FirestoreUserProfile
import com.example.data.firestore.FirestoreVpnRepository
import com.example.domain.model.AccountTier
import com.example.domain.model.DeviceRecord
import com.example.domain.model.DiagnosticCheckItem
import com.example.domain.model.HelpFaqItem
import com.example.domain.model.SecurityFeatureItem
import com.example.domain.model.ServerCategory
import com.example.domain.model.ServerNode
import com.example.domain.model.SubscriptionPlanSpec
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnProtocol
import com.example.domain.model.WorldContinent
import com.example.security.SecurityPostureEvaluator
import com.example.vpn.StagedVpnTunnelController
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LocationTab(val label: String) {
  ALL("All Countries"),
  FAVORITES("Favorites"),
  RECENT("Recent"),
}

data class CountrySummary(
  val countryId: String,
  val countryName: String,
  val countryCode: String,
  val continent: String,
  val flag: String,
  val serverCount: Int,
  val hasFreeNode: Boolean,
  val hasPremiumNode: Boolean,
)

data class AppDashboardUiState(
  val selectedContinent: WorldContinent = WorldContinent.ALL,
  val selectedCategory: ServerCategory = ServerCategory.ALL,
  val activeLocationTab: LocationTab = LocationTab.ALL,
  val searchQuery: String = "",
  val selectedProtocolFilter: VpnProtocol? = null,
  val cataloguePage: Int = 1,
  val pageSize: Int = 10,
  val wireGuardMtu: Int = 1420,
  val wireGuardKeepaliveSec: Int = 25,
  val speedTestNotice: String? = null,
  val diagnosticsChecks: List<DiagnosticCheckItem> = emptyList(),
  val securityFeatures: List<SecurityFeatureItem> = emptyList(),
  val stagedNotice: String? = null,
  val userProfile: FirestoreUserProfile? = null,
  val subscription: FirestoreSubscription? = null,
  val registeredDevices: List<DeviceRecord> = emptyList(),
  val selectedServer: ServerNode? = null,
  val isMutatingProfileOrDevice: Boolean = false,
  val actionStatusMessage: String? = null,
  val firestoreErrorMessage: String? = null,
)

class TjVpnMainViewModel(
  catalogueRepositoryOverride: ServerCatalogueRepository? = null,
  private val tunnelController: StagedVpnTunnelController = StagedVpnTunnelController(),
  private val firestoreRepo: FirestoreVpnRepository? = null,
  private val currentUserId: String? = null,
) : ViewModel() {

  private val catalogueRepository: ServerCatalogueRepository =
    catalogueRepositoryOverride
      ?: if (firestoreRepo != null) {
        FirestoreServerCatalogueRepository(firestoreRepo = firestoreRepo, scope = viewModelScope)
      } else {
        UnconfiguredServerCatalogueRepository()
      }

  private val _uiState = MutableStateFlow(AppDashboardUiState())
  val uiState: StateFlow<AppDashboardUiState> = _uiState.asStateFlow()

  val catalogueState: StateFlow<ServerCatalogueState> = catalogueRepository.catalogueState
  val connectionState: StateFlow<VpnConnectionState> = tunnelController.connectionState
  val favoriteIds: StateFlow<Set<String>> = catalogueRepository.favoriteServerIds
  val recentIds: StateFlow<List<String>> = catalogueRepository.recentServerIds

  private val listenerJobs = mutableListOf<Job>()
  private var activeBoundUserId: String? = null
  private var hasBoundInitialSession = false

  init {
    bindSession(currentUserId)
  }

  fun bindSession(userId: String?) {
    if (hasBoundInitialSession && activeBoundUserId == userId) return
    hasBoundInitialSession = true
    activeBoundUserId = userId

    listenerJobs.forEach { it.cancel() }
    listenerJobs.clear()
    (catalogueRepository as? FirestoreServerCatalogueRepository)?.stopAndClear()

    _uiState.update {
      it.copy(
        userProfile = null,
        subscription = null,
        registeredDevices = emptyList(),
        selectedServer = null,
        actionStatusMessage = null,
        firestoreErrorMessage = null,
      )
    }

    val repo = firestoreRepo ?: return
    if (userId.isNullOrBlank() || userId == LOCAL_PREVIEW_UID) {
      return
    }

    (catalogueRepository as? FirestoreServerCatalogueRepository)?.startListening()

    listenerJobs +=
      viewModelScope.launch {
        repo
          .observeUserProfile(userId)
          .catch { err -> surfaceFirestoreFlowError(err) }
          .collect { profile -> _uiState.update { it.copy(userProfile = profile) } }
      }

    listenerJobs +=
      viewModelScope.launch {
        repo
          .observeSubscription(userId)
          .catch { err -> surfaceFirestoreFlowError(err) }
          .collect { sub -> _uiState.update { it.copy(subscription = sub) } }
      }

    listenerJobs +=
      viewModelScope.launch {
        repo
          .observeDevices(userId)
          .catch { err -> surfaceFirestoreFlowError(err) }
          .collect { devices -> _uiState.update { it.copy(registeredDevices = devices) } }
      }
  }

  private fun surfaceFirestoreFlowError(err: Throwable) {
    val fsErr =
      generateSequence(err) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    if (fsErr == null && err is CancellationException) throw err
    _uiState.update {
      it.copy(
        firestoreErrorMessage =
          fsErr?.localizedMessage ?: err.localizedMessage ?: "Cloud sync unavailable."
      )
    }
  }

  override fun onCleared() {
    super.onCleared()
    listenerJobs.forEach { it.cancel() }
    listenerJobs.clear()
    (catalogueRepository as? FirestoreServerCatalogueRepository)?.stopAndClear()
  }

  val subscriptionPlans: List<SubscriptionPlanSpec> =
    listOf(
      SubscriptionPlanSpec(
        tier = AccountTier.GUEST,
        title = "Guest Access",
        subtitle = "Short-lived temporary identity without registration",
        priceLabel = "Free • Temporary",
        maxDevices = "1 temporary session",
        highlights =
          listOf(
            "No sign-up required",
            "Least-privilege access credentials",
            "Upgrade anytime with Google Sign-In",
          ),
      ),
      SubscriptionPlanSpec(
        tier = AccountTier.FREE,
        title = "Free Account",
        subtitle = "Verified account with standard WireGuard nodes",
        priceLabel = "$0 / month",
        maxDevices = "Up to 2 devices",
        highlights =
          listOf(
            "Google Sign-In or Email/Password",
            "Access to free WireGuard servers",
            "Device management & DNS protection",
          ),
      ),
      SubscriptionPlanSpec(
        tier = AccountTier.PREMIUM,
        title = "Premium Privacy",
        subtitle = "Full global expansion & multi-hop priority",
        priceLabel = "Admin / Billing Grant",
        maxDevices = "Up to 5 devices",
        highlights =
          listOf(
            "All global countries as nodes deploy",
            "Multi-hop WireGuard routing (M8)",
            "Priority bandwidth & dedicated device slots",
          ),
      ),
    )

  val helpFaqs: List<HelpFaqItem> =
    listOf(
      HelpFaqItem(
        id = "m3_auth",
        question = "How are accounts, devices, and servers synchronized?",
        answer =
          "Firebase Authentication verifies your identity, Cloud Firestore stores your user profile, device list, and subscription tier, and only backend-verified HEALTHY WireGuard nodes appear in the catalogue.",
      ),
      HelpFaqItem(
        id = "m2_tunnel",
        question = "Why doesn't the Connect button start a VPN tunnel yet?",
        answer =
          "Milestone 3 connects live Firebase authentication, Cloud Firestore, and the backend/admin control plane. Genuine Linux WireGuard servers (Milestone 4) and Android VpnService packet routing (Milestone 5) are implemented next without any simulated tunnels.",
      ),
      HelpFaqItem(
        id = "kill_switch",
        question = "How does Android Always-On VPN differ from in-app Kill Switch?",
        answer =
          "Android 7+ includes system-level 'Always-on VPN' and 'Block connections without VPN' enforced directly by the OS. Our in-app Kill Switch & Auto-Reconnect (Milestone 6) adds connection drop guards inside the app.",
      ),
      HelpFaqItem(
        id = "key_custody",
        question = "Where are my WireGuard encryption keys stored?",
        answer =
          "Your WireGuard private key is generated exclusively on your Android device and protected with Android Keystore. Only your public key is registered with the VPN server.",
      ),
    )

  fun inspectDevice(context: Context) {
    val features = SecurityPostureEvaluator.buildSecurityFeatures(context)
    val diagnostics = SecurityPostureEvaluator.runLocalDiagnostics(context)
    _uiState.update { it.copy(securityFeatures = features, diagnosticsChecks = diagnostics) }
  }

  fun onConnectTapped() {
    viewModelScope.launch {
      val notice = tunnelController.requestStagedConnect()
      _uiState.update { it.copy(stagedNotice = notice) }
    }
  }

  fun dismissTunnelNotice() {
    tunnelController.clearNotice()
    _uiState.update { it.copy(stagedNotice = null) }
  }

  fun selectContinent(continent: WorldContinent) {
    _uiState.update { it.copy(selectedContinent = continent, cataloguePage = 1) }
  }

  fun selectCategory(category: ServerCategory) {
    _uiState.update { it.copy(selectedCategory = category, cataloguePage = 1) }
  }

  fun selectLocationTab(tab: LocationTab) {
    _uiState.update { it.copy(activeLocationTab = tab, cataloguePage = 1) }
  }

  fun updateSearchQuery(query: String) {
    _uiState.update { it.copy(searchQuery = query, cataloguePage = 1) }
  }

  fun nextCataloguePage(totalPages: Int) {
    _uiState.update {
      if (it.cataloguePage < totalPages) it.copy(cataloguePage = it.cataloguePage + 1) else it
    }
  }

  fun previousCataloguePage() {
    _uiState.update {
      if (it.cataloguePage > 1) it.copy(cataloguePage = it.cataloguePage - 1) else it
    }
  }

  fun selectServer(server: ServerNode) {
    _uiState.update {
      it.copy(
        selectedServer = server,
        actionStatusMessage =
          "Selected ${server.city}, ${server.countryName}. WireGuard tunnel activates in Milestone 5.",
      )
    }
    viewModelScope.launch { catalogueRepository.recordRecent(server.serverId) }
  }

  fun toggleFavoriteServer(serverId: String) {
    viewModelScope.launch { catalogueRepository.toggleFavorite(serverId) }
  }

  fun registerCurrentDevice() {
    val repo = firestoreRepo ?: return
    val uid = activeBoundUserId ?: currentUserId ?: return
    if (uid == LOCAL_PREVIEW_UID) {
      _uiState.update {
        it.copy(actionStatusMessage = "Sign in with a Firebase account to register cloud devices.")
      }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isMutatingProfileOrDevice = true, actionStatusMessage = null) }
      val res = repo.registerCurrentDevice(uid)
      _uiState.update {
        it.copy(
          isMutatingProfileOrDevice = false,
          actionStatusMessage =
            res.fold(
              onSuccess = { dev -> "Registered ${dev.deviceName} in Firestore." },
              onFailure = { err -> err.localizedMessage ?: "Failed to register device." },
            ),
        )
      }
    }
  }

  fun deleteRegisteredDevice(deviceId: String) {
    val repo = firestoreRepo ?: return
    val uid = activeBoundUserId ?: currentUserId ?: return
    if (uid == LOCAL_PREVIEW_UID) return
    viewModelScope.launch {
      _uiState.update { it.copy(isMutatingProfileOrDevice = true, actionStatusMessage = null) }
      val res = repo.deleteDevice(uid, deviceId)
      _uiState.update {
        it.copy(
          isMutatingProfileOrDevice = false,
          actionStatusMessage =
            res.fold(
              onSuccess = { "Removed device $deviceId." },
              onFailure = { err -> err.localizedMessage ?: "Failed to remove device." },
            ),
        )
      }
    }
  }

  fun updateDisplayName(newName: String) {
    val repo = firestoreRepo ?: return
    val uid = activeBoundUserId ?: currentUserId ?: return
    if (uid == LOCAL_PREVIEW_UID) return
    viewModelScope.launch {
      _uiState.update { it.copy(isMutatingProfileOrDevice = true, actionStatusMessage = null) }
      val res = repo.updateUsername(uid, newName)
      _uiState.update {
        it.copy(
          isMutatingProfileOrDevice = false,
          actionStatusMessage =
            res.fold(
              onSuccess = { "Updated username to ${newName.trim()}." },
              onFailure = { err -> err.localizedMessage ?: "Failed to update username." },
            ),
        )
      }
    }
  }

  fun clearActionMessage() {
    _uiState.update { it.copy(actionStatusMessage = null, firestoreErrorMessage = null) }
  }

  fun updateWireGuardMtu(mtu: Int) {
    _uiState.update { it.copy(wireGuardMtu = mtu.coerceIn(1280, 1480)) }
  }

  fun updateWireGuardKeepalive(sec: Int) {
    _uiState.update { it.copy(wireGuardKeepaliveSec = sec.coerceIn(15, 60)) }
  }

  fun requestSpeedTest() {
    _uiState.update {
      it.copy(
        speedTestNotice =
          "Speed testing activates once a live WireGuard tunnel is connected in Milestone 5. No synthetic speeds are displayed."
      )
    }
  }

  fun refreshCatalogue() {
    viewModelScope.launch { catalogueRepository.refreshCatalogue() }
  }

  fun filterServers(
    servers: List<ServerNode>,
    favoriteServerIds: Set<String>,
    recentServerIds: List<String>,
    countryFilter: String? = null,
  ): List<ServerNode> {
    val state = _uiState.value
    val query = state.searchQuery.trim().lowercase()
    return servers.filter { server ->
      val tabMatch =
        when (state.activeLocationTab) {
          LocationTab.ALL -> true
          LocationTab.FAVORITES -> server.serverId in favoriteServerIds
          LocationTab.RECENT -> server.serverId in recentServerIds
        }
      val continentMatch =
        state.selectedContinent == WorldContinent.ALL ||
          server.continent.equals(state.selectedContinent.displayName, ignoreCase = true)
      val categoryMatch =
        when (state.selectedCategory) {
          ServerCategory.ALL, ServerCategory.STANDARD -> true
          ServerCategory.FREE -> !server.requiresPremium
          ServerCategory.PREMIUM -> server.requiresPremium
          ServerCategory.SECURE_CORE -> false // Multi-hop deploys in Milestone 8
        }
      val countryMatch =
        countryFilter.isNullOrBlank() ||
          countryFilter.equals("Unprovisioned", ignoreCase = true) ||
          server.countryName.equals(countryFilter, ignoreCase = true)
      val queryMatch =
        query.isEmpty() ||
          server.countryName.lowercase().contains(query) ||
          server.city.lowercase().contains(query) ||
          server.countryCode.lowercase().contains(query)
      tabMatch && continentMatch && categoryMatch && countryMatch && queryMatch
    }
  }

  fun currentDevicePreviewRecord(): DeviceRecord {
    return DeviceRecord(
      deviceId = "local-device-preview",
      deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
      osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
      publicKeyFingerprint = null,
      isCurrentDevice = true,
    )
  }

  companion object {
    const val LOCAL_PREVIEW_UID = "local-guest-preview"
  }
}
