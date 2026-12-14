package com.example.authentication

import android.content.Context
import android.util.Log
import com.example.data.firestore.FirestoreVpnRepository
import com.example.domain.model.AccountTier
import com.example.domain.model.SessionIdentity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/**
 * Production Milestone 3 AuthRepository backed by Firebase Authentication, Jetpack Credential Manager
 * (Google Sign-In), and Firestore user/device persistence.
 */
class FirebaseAuthRepository(
  private val appContext: Context,
  private val firestoreRepo: FirestoreVpnRepository = FirestoreVpnRepository(appContext),
  private val auth: FirebaseAuth = Firebase.auth,
) : AuthRepository {

  private val _currentSession = MutableStateFlow(auth.currentUser?.toSessionIdentity())
  override val currentSession: StateFlow<SessionIdentity?> = _currentSession.asStateFlow()
  override val isBackendConfigured: Boolean = true

  private val authListener =
    FirebaseAuth.AuthStateListener { firebaseAuth ->
      val user = firebaseAuth.currentUser
      if (user != null) {
        _currentSession.value = user.toSessionIdentity()
      } else if (_currentSession.value?.uid != GUEST_LOCAL_PREVIEW_UID) {
        _currentSession.value = null
      }
    }

  init {
    auth.addAuthStateListener(authListener)
  }

  override suspend fun attemptSilentGoogleSignIn(context: Context) {
    if (auth.currentUser != null) {
      syncSignedInUser(auth.currentUser!!)
      return
    }
    when (val result = GoogleSignInHelper.attemptSilentAutoSignIn(context, auth)) {
      is GoogleSignInResult.TokenReady -> {
        try {
          val authResult = auth.signInWithCredential(result.credential).await()
          authResult.user?.let { syncSignedInUser(it) }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.w(TAG, "Silent sign-in exchange skipped: ${e.message}")
        }
      }
      else -> Unit
    }
  }

  override suspend fun signInWithGoogle(context: Context?): AuthActionOutcome {
    val hostContext = context ?: appContext
    return when (val credResult = GoogleSignInHelper.launchInteractiveGoogleSignIn(hostContext)) {
      is GoogleSignInResult.Cancelled -> AuthActionOutcome.Idle
      is GoogleSignInResult.Failed -> AuthActionOutcome.ErrorMessage(credResult.message)
      is GoogleSignInResult.TokenReady -> {
        try {
          val existingUser = auth.currentUser
          val authResult =
            if (existingUser != null && existingUser.isAnonymous) {
              // Preserve existing UID & Firestore records when upgrading an anonymous guest account
              existingUser.linkWithCredential(credResult.credential).await()
            } else {
              auth.signInWithCredential(credResult.credential).await()
            }
          val signedInUser =
            authResult.user
              ?: return AuthActionOutcome.ErrorMessage("Firebase sign-in returned no user.")
          val session = syncSignedInUser(signedInUser)
          AuthActionOutcome.Authenticated(
            session = session,
            message = "Signed in securely as ${session.displayName}.",
          )
        } catch (e: FirebaseAuthUserCollisionException) {
          AuthActionOutcome.ErrorMessage(
            "This Google account is already linked to another TJ🪾VPN profile. Sign out of Guest mode and sign in directly with Google."
          )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.e(TAG, "Firebase Google credential exchange failed", e)
          AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Firebase authentication failed.")
        }
      }
    }
  }

  override suspend fun signInWithEmail(email: String, password: String): AuthActionOutcome {
    return AuthActionOutcome.ProviderSetupRequired(
      "Google Sign-In is active and provisioned via Credential Manager. Tap 'Sign in with Google' below, or enable the Email/Password provider in Firebase Console (Project gen-lang-client-0750109919) before using password sign-in."
    )
  }

  override suspend fun registerWithEmail(
    username: String,
    email: String,
    password: String,
  ): AuthActionOutcome {
    return try {
      val currentUser = auth.currentUser
      val authResult =
        if (currentUser != null && currentUser.isAnonymous) {
          val cred = com.google.firebase.auth.EmailAuthProvider.getCredential(email, password)
          currentUser.linkWithCredential(cred).await()
        } else {
          auth.createUserWithEmailAndPassword(email, password).await()
        }
      val user =
        authResult.user
          ?: return AuthActionOutcome.ErrorMessage("Account creation returned no user.")
      user
        .updateProfile(UserProfileChangeRequest.Builder().setDisplayName(username).build())
        .await()
      user.sendEmailVerification().await()
      val session = syncSignedInUser(user, preferredUsername = username)
      AuthActionOutcome.Authenticated(
        session = session,
        message = "Account created and verification email sent to $email.",
      )
    } catch (e: FirebaseAuthUserCollisionException) {
      AuthActionOutcome.ErrorMessage("An account already exists with $email.")
    } catch (e: FirebaseAuthException) {
      if (e.errorCode == "ERROR_OPERATION_NOT_ALLOWED") {
        AuthActionOutcome.ProviderSetupRequired(
          "Email/Password sign-up is disabled in Firebase Console for gen-lang-client-0750109919. Use 'Continue with Google' or enable Email/Password under Authentication -> Sign-in method."
        )
      } else {
        AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Registration failed.")
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Registration failed.")
    }
  }

  override suspend fun sendPasswordReset(email: String): AuthActionOutcome {
    return try {
      auth.sendPasswordResetEmail(email).await()
      AuthActionOutcome.SuccessMessage("Password reset instructions sent to $email.")
    } catch (e: FirebaseAuthException) {
      if (e.errorCode == "ERROR_OPERATION_NOT_ALLOWED") {
        AuthActionOutcome.ProviderSetupRequired(
          "Email/Password recovery requires enabling Email/Password in Firebase Console. Use Google Sign-In if you registered with Google."
        )
      } else {
        AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Unable to send reset email.")
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Unable to send reset email.")
    }
  }

  override suspend fun resendEmailVerification(): AuthActionOutcome {
    val user = auth.currentUser
      ?: return AuthActionOutcome.ErrorMessage("Sign in first before requesting verification.")
    if (user.isEmailVerified) {
      return AuthActionOutcome.SuccessMessage("Your email address is already verified.")
    }
    return try {
      user.sendEmailVerification().await()
      AuthActionOutcome.SuccessMessage("Verification email sent to ${user.email}.")
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Failed to send verification email.")
    }
  }

  override suspend fun checkEmailVerification(): AuthActionOutcome {
    val user = auth.currentUser
      ?: return AuthActionOutcome.ErrorMessage("No active account session to check.")
    return try {
      user.reload().await()
      val refreshed = auth.currentUser ?: user
      val session = syncSignedInUser(refreshed)
      if (refreshed.isEmailVerified) {
        AuthActionOutcome.Authenticated(session, "Email verified successfully.")
      } else {
        AuthActionOutcome.ErrorMessage("Email is not verified yet. Check your inbox and tap again.")
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Failed to refresh verification status.")
    }
  }

  override suspend fun enterGuestPreviewSession(): AuthActionOutcome {
    val preview =
      SessionIdentity(
        uid = GUEST_LOCAL_PREVIEW_UID,
        accountId = "LOCAL-PREVIEW",
        displayName = "Guest Preview",
        email = null,
        tier = AccountTier.GUEST,
        isGuest = true,
        emailVerified = false,
      )
    _currentSession.value = preview
    return AuthActionOutcome.GuestPreviewReady(preview)
  }

  override suspend fun signOutLocalSession(context: Context?) {
    if (_currentSession.value?.uid == GUEST_LOCAL_PREVIEW_UID && auth.currentUser == null) {
      _currentSession.value = null
      return
    }
    GoogleSignInHelper.clearCredentialStateAndSignOut(context ?: appContext, auth)
    _currentSession.value = null
  }

  override suspend fun requestAccountDeletion(context: Context?): AuthActionOutcome {
    if (_currentSession.value?.uid == GUEST_LOCAL_PREVIEW_UID && auth.currentUser == null) {
      _currentSession.value = null
      return AuthActionOutcome.Idle
    }
    val user = auth.currentUser ?: return AuthActionOutcome.Idle
    return try {
      user.delete().await()
      GoogleSignInHelper.clearCredentialStateAndSignOut(context ?: appContext, auth)
      _currentSession.value = null
      AuthActionOutcome.Idle
    } catch (e: FirebaseAuthRecentLoginRequiredException) {
      AuthActionOutcome.ErrorMessage(
        "For security, please sign out and sign back in with Google before deleting your account."
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AuthActionOutcome.ErrorMessage(e.localizedMessage ?: "Failed to delete account.")
    }
  }

  private suspend fun syncSignedInUser(
    user: FirebaseUser,
    preferredUsername: String? = null,
  ): SessionIdentity {
    val profileResult = firestoreRepo.upsertUserProfileOnSignIn(user, preferredUsername)
    firestoreRepo.registerCurrentDevice(user.uid)
    val profile = profileResult.getOrNull()
    val session =
      SessionIdentity(
        uid = user.uid,
        accountId = user.uid.take(12).uppercase(),
        displayName = profile?.username ?: user.displayName ?: "TJ User",
        email = user.email,
        tier = profile?.toAccountTier() ?: if (user.isAnonymous) AccountTier.GUEST else AccountTier.FREE,
        isGuest = user.isAnonymous,
        emailVerified = user.isEmailVerified,
      )
    _currentSession.value = session
    return session
  }

  private fun FirebaseUser.toSessionIdentity(): SessionIdentity {
    return SessionIdentity(
      uid = uid,
      accountId = uid.take(12).uppercase(),
      displayName = displayName?.takeIf { it.isNotBlank() }
        ?: email?.substringBefore("@")
        ?: if (isAnonymous) "Guest User" else "TJ User",
      email = email,
      tier = if (isAnonymous) AccountTier.GUEST else AccountTier.FREE,
      isGuest = isAnonymous,
      emailVerified = isEmailVerified,
    )
  }

  private companion object {
    const val TAG = "FirebaseAuthRepo"
    const val GUEST_LOCAL_PREVIEW_UID = "local-guest-preview"
  }
}
