package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.firestore.FirestoreCountry
import com.example.data.firestore.FirestoreVpnRepository
import com.example.domain.model.ServerNode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.tjVpnDataStore by preferencesDataStore(name = "tj_vpn_ui_preferences")

sealed interface ServerCatalogueState {
  data object Loading : ServerCatalogueState

  data object BackendUnconfigured : ServerCatalogueState

  data class Ready(
    val servers: List<ServerNode>,
    val countries: List<FirestoreCountry> = emptyList(),
  ) : ServerCatalogueState

  data class Error(val message: String) : ServerCatalogueState
}

interface ServerCatalogueRepository {
  val catalogueState: StateFlow<ServerCatalogueState>
  val favoriteServerIds: StateFlow<Set<String>>
  val recentServerIds: StateFlow<List<String>>

  suspend fun refreshCatalogue()

  suspend fun toggleFavorite(serverId: String)

  suspend fun recordRecent(serverId: String) {}
}

/**
 * In-memory fallback repository used in unit/UI tests when Firestore runtime is not instantiated.
 * Never invents fake servers, countries, latencies, or capacities.
 */
class UnconfiguredServerCatalogueRepository : ServerCatalogueRepository {
  private val _catalogueState =
    MutableStateFlow<ServerCatalogueState>(ServerCatalogueState.BackendUnconfigured)
  override val catalogueState: StateFlow<ServerCatalogueState> = _catalogueState.asStateFlow()

  private val _favoriteServerIds = MutableStateFlow<Set<String>>(emptySet())
  override val favoriteServerIds: StateFlow<Set<String>> = _favoriteServerIds.asStateFlow()

  private val _recentServerIds = MutableStateFlow<List<String>>(emptyList())
  override val recentServerIds: StateFlow<List<String>> = _recentServerIds.asStateFlow()

  override suspend fun refreshCatalogue() {
    _catalogueState.value = ServerCatalogueState.BackendUnconfigured
  }

  override suspend fun toggleFavorite(serverId: String) {
    val current = _favoriteServerIds.value
    _favoriteServerIds.value =
      if (serverId in current) current - serverId else current + serverId
  }

  override suspend fun recordRecent(serverId: String) {
    _recentServerIds.value =
      (listOf(serverId) + _recentServerIds.value.filterNot { it == serverId }).take(10)
  }
}

/**
 * Production Milestone 3 repository backed by authenticated Firestore snapshot listeners. Never
 * queries protected collections while unauthenticated and tears down listeners explicitly on sign-out.
 */
class FirestoreServerCatalogueRepository(
  private val firestoreRepo: FirestoreVpnRepository,
  private val scope: CoroutineScope,
  private val auth: FirebaseAuth = Firebase.auth,
) : ServerCatalogueRepository {

  private val _catalogueState =
    MutableStateFlow<ServerCatalogueState>(
      if (auth.currentUser == null) ServerCatalogueState.Ready(emptyList(), emptyList())
      else ServerCatalogueState.Loading
    )
  override val catalogueState: StateFlow<ServerCatalogueState> = _catalogueState.asStateFlow()

  private val _favoriteServerIds = MutableStateFlow<Set<String>>(emptySet())
  override val favoriteServerIds: StateFlow<Set<String>> = _favoriteServerIds.asStateFlow()

  private val _recentServerIds = MutableStateFlow<List<String>>(emptyList())
  override val recentServerIds: StateFlow<List<String>> = _recentServerIds.asStateFlow()

  private var listenerJob: Job? = null

  fun startListening() {
    if (auth.currentUser == null) {
      stopAndClear()
      return
    }
    if (listenerJob?.isActive == true) return
    _catalogueState.value = ServerCatalogueState.Loading
    listenerJob =
      scope.launch {
        combine(
            firestoreRepo.observeCountries(),
            firestoreRepo.observeHealthyServers(),
          ) { countries, servers ->
            ServerCatalogueState.Ready(servers = servers, countries = countries)
          }
          .catch { error ->
            val fsErr =
              generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            _catalogueState.value =
              ServerCatalogueState.Error(
                fsErr?.localizedMessage
                  ?: error.localizedMessage
                  ?: "Unable to load live server directory from Firestore."
              )
          }
          .collect { readyState -> _catalogueState.value = readyState }
      }
  }

  fun stopAndClear() {
    listenerJob?.cancel()
    listenerJob = null
    _catalogueState.value = ServerCatalogueState.Ready(emptyList(), emptyList())
    _favoriteServerIds.value = emptySet()
    _recentServerIds.value = emptyList()
  }

  override suspend fun refreshCatalogue() {
    listenerJob?.cancel()
    listenerJob = null
    startListening()
  }

  override suspend fun toggleFavorite(serverId: String) {
    val current = _favoriteServerIds.value
    _favoriteServerIds.value =
      if (serverId in current) current - serverId else current + serverId
  }

  override suspend fun recordRecent(serverId: String) {
    _recentServerIds.value =
      (listOf(serverId) + _recentServerIds.value.filterNot { it == serverId }).take(10)
  }
}

class UiPreferencesRepository(private val context: Context) {
  private val darkThemeKey = booleanPreferencesKey("dark_theme_enabled")
  private val notificationsEnabledKey = booleanPreferencesKey("notifications_enabled")

  val isDarkThemeFlow: Flow<Boolean> =
    context.tjVpnDataStore.data.map { prefs -> prefs[darkThemeKey] ?: true }

  val notificationsEnabledFlow: Flow<Boolean> =
    context.tjVpnDataStore.data.map { prefs -> prefs[notificationsEnabledKey] ?: true }

  suspend fun setDarkTheme(enabled: Boolean) {
    context.tjVpnDataStore.edit { prefs -> prefs[darkThemeKey] = enabled }
  }

  suspend fun setNotificationsEnabled(enabled: Boolean) {
    context.tjVpnDataStore.edit { prefs -> prefs[notificationsEnabledKey] = enabled }
  }
}
