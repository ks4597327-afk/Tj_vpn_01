package com.example.authentication

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

sealed interface GoogleSignInResult {
  data class TokenReady(val idToken: String, val credential: AuthCredential) : GoogleSignInResult

  data object Cancelled : GoogleSignInResult

  data class Failed(val message: String) : GoogleSignInResult
}

object GoogleSignInHelper {
  private const val TAG = "Auth"

  suspend fun attemptSilentAutoSignIn(
    context: Context,
    auth: FirebaseAuth,
  ): GoogleSignInResult {
    if (auth.currentUser != null) return GoogleSignInResult.Cancelled
    val activity = context.findActivity() ?: return GoogleSignInResult.Cancelled
    val clientId =
      try {
        context.getString(R.string.default_web_client_id)
      } catch (_: Exception) {
        return GoogleSignInResult.Cancelled
      }
    val credentialManager = CredentialManager.create(context)
    val googleIdOption =
      GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()

    return try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        GoogleSignInResult.TokenReady(
          idToken = token,
          credential = GoogleAuthProvider.getCredential(token, null),
        )
      } else {
        GoogleSignInResult.Cancelled
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      GoogleSignInResult.Cancelled
    }
  }

  suspend fun launchInteractiveGoogleSignIn(context: Context): GoogleSignInResult {
    val activity =
      context.findActivity()
        ?: return GoogleSignInResult.Failed(
          "Unable to launch Google Sign-In without an Activity context."
        )
    val clientId =
      try {
        context.getString(R.string.default_web_client_id)
      } catch (_: Exception) {
        return GoogleSignInResult.Failed(
          "Google Sign-In configuration missing: default_web_client_id not found."
        )
      }

    val credentialManager = CredentialManager.create(context)
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()

    return try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        GoogleSignInResult.TokenReady(
          idToken = token,
          credential = GoogleAuthProvider.getCredential(token, null),
        )
      } else {
        GoogleSignInResult.Failed("Unexpected credential type returned by Credential Manager.")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
      GoogleSignInResult.Cancelled
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Google Sign-In failed", e)
      GoogleSignInResult.Failed(e.localizedMessage ?: "Google Sign-In failed.")
    }
  }

  suspend fun clearCredentialStateAndSignOut(context: Context, auth: FirebaseAuth) {
    withContext(NonCancellable) {
      try {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w(TAG, "Failed to clear credential state: ${e.message}")
      } finally {
        auth.signOut()
      }
    }
  }
}
