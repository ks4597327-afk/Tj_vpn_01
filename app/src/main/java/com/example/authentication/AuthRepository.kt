package com.example.authentication

import android.content.Context
import com.example.domain.model.AccountTier
import com.example.domain.model.SessionIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthActionOutcome {
  data object Idle : AuthActionOutcome

  data object Loading : AuthActionOutcome

  data class Authenticated(val session: SessionIdentity, val message: String? = null) :
    AuthActionOutcome

  data class SuccessMessage(val message: String) : AuthActionOutcome

  data class ProviderSetupRequired(val message: String) : AuthActionOutcome

  data class BackendUnavailable(val message: String) : AuthActionOutcome

  data class ValidationError(val message: String) : AuthActionOutcome

  data class ErrorMessage(val message: String) : AuthActionOutcome

  data class GuestPreviewReady(val session: SessionIdentity) : AuthActionOutcome
}

interface AuthRepository {
  val currentSession: StateFlow<SessionIdentity?>
  val isBackendConfigured: Boolean

  suspend fun signInWithEmail(email: String, password: String): AuthActionOutcome

  suspend fun registerWithEmail(
    username: String,
    email: String,
    password: String,
  ): AuthActionOutcome

  suspend fun signInWithGoogle(context: Context? = null): AuthActionOutcome

  suspend fun attemptSilentGoogleSignIn(context: Context) {}

  suspend fun sendPasswordReset(email: String): AuthActionOutcome

  suspend fun resendEmailVerification(): AuthActionOutcome

  suspend fun checkEmailVerification(): AuthActionOutcome

  suspend fun enterGuestPreviewSession(): AuthActionOutcome

  suspend fun signOutLocalSession(context: Context? = null)

  suspend fun requestAccountDeletion(context: Context? = null): AuthActionOutcome
}

/**
 * Local in-memory repository used by unit/Robolectric UI tests when Firebase runtime is not
 * exercised directly. Production runtime uses [FirebaseAuthRepository].
 */
class StagedAuthRepository : AuthRepository {
  private val _currentSession = MutableStateFlow<SessionIdentity?>(null)
  override val currentSession: StateFlow<SessionIdentity?> = _currentSession.asStateFlow()
  override val isBackendConfigured: Boolean = false

  override suspend fun signInWithEmail(email: String, password: String): AuthActionOutcome {
    return AuthActionOutcome.BackendUnavailable(
      "Email sign-in requires Firebase Authentication (Milestone 3). No session was created."
    )
  }

  override suspend fun registerWithEmail(
    username: String,
    email: String,
    password: String,
  ): AuthActionOutcome {
    return AuthActionOutcome.BackendUnavailable(
      "Account registration requires Firebase Authentication & backend verification (Milestone 3)."
    )
  }

  override suspend fun signInWithGoogle(context: Context?): AuthActionOutcome {
    return AuthActionOutcome.BackendUnavailable(
      "Google Sign-In via Credential Manager requires a live Activity host."
    )
  }

  override suspend fun sendPasswordReset(email: String): AuthActionOutcome {
    return AuthActionOutcome.BackendUnavailable(
      "Password recovery emails require Firebase Authentication (Milestone 3)."
    )
  }

  override suspend fun resendEmailVerification(): AuthActionOutcome {
    return AuthActionOutcome.BackendUnavailable(
      "Email verification requires an active Firebase Auth account (Milestone 3)."
    )
  }

  override suspend fun checkEmailVerification(): AuthActionOutcome {
    return AuthActionOutcome.BackendUnavailable(
      "Verification status requires an active Firebase Auth session."
    )
  }

  override suspend fun enterGuestPreviewSession(): AuthActionOutcome {
    val guestSession =
      SessionIdentity(
        uid = "guest-preview-unprovisioned",
        accountId = "PENDING-M3-GUEST",
        displayName = "Guest Preview",
        email = null,
        tier = AccountTier.GUEST,
        isGuest = true,
        emailVerified = false,
      )
    _currentSession.value = guestSession
    return AuthActionOutcome.GuestPreviewReady(guestSession)
  }

  override suspend fun signOutLocalSession(context: Context?) {
    _currentSession.value = null
  }

  override suspend fun requestAccountDeletion(context: Context?): AuthActionOutcome {
    val active = _currentSession.value
    if (active == null || active.isGuest) {
      _currentSession.value = null
      return AuthActionOutcome.Idle
    }
    return AuthActionOutcome.BackendUnavailable(
      "Cloud account deletion requires Firebase re-authentication."
    )
  }
}
