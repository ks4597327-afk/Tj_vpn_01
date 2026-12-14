package com.example.authentication

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.util.FormValidators
import com.example.core.util.ValidationResult
import com.example.domain.model.SessionIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
  val loginEmail: String = "",
  val loginPassword: String = "",
  val loginEmailError: String? = null,
  val loginPasswordError: String? = null,
  val registerUsername: String = "",
  val registerEmail: String = "",
  val registerPassword: String = "",
  val registerConfirmPassword: String = "",
  val registerUsernameError: String? = null,
  val registerEmailError: String? = null,
  val registerPasswordError: String? = null,
  val registerConfirmError: String? = null,
  val forgotEmail: String = "",
  val forgotEmailError: String? = null,
  val outcome: AuthActionOutcome = AuthActionOutcome.Idle,
  val localAvatarUri: String? = null,
)

class AuthViewModel(
  private val repository: AuthRepository = StagedAuthRepository(),
) : ViewModel() {
  private val _uiState = MutableStateFlow(AuthUiState())
  val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

  val currentSession: StateFlow<SessionIdentity?> = repository.currentSession
  val isBackendConfigured: Boolean = repository.isBackendConfigured

  fun updateLoginEmail(value: String) {
    _uiState.update { it.copy(loginEmail = value, loginEmailError = null, outcome = AuthActionOutcome.Idle) }
  }

  fun updateLoginPassword(value: String) {
    _uiState.update { it.copy(loginPassword = value, loginPasswordError = null, outcome = AuthActionOutcome.Idle) }
  }

  fun updateRegisterUsername(value: String) {
    _uiState.update { it.copy(registerUsername = value, registerUsernameError = null, outcome = AuthActionOutcome.Idle) }
  }

  fun updateRegisterEmail(value: String) {
    _uiState.update { it.copy(registerEmail = value, registerEmailError = null, outcome = AuthActionOutcome.Idle) }
  }

  fun updateRegisterPassword(value: String) {
    _uiState.update { it.copy(registerPassword = value, registerPasswordError = null, outcome = AuthActionOutcome.Idle) }
  }

  fun updateRegisterConfirmPassword(value: String) {
    _uiState.update { it.copy(registerConfirmPassword = value, registerConfirmError = null, outcome = AuthActionOutcome.Idle) }
  }

  fun updateForgotEmail(value: String) {
    _uiState.update { it.copy(forgotEmail = value, forgotEmailError = null, outcome = AuthActionOutcome.Idle) }
  }

  fun updateLocalAvatarUri(uri: String?) {
    _uiState.update { it.copy(localAvatarUri = uri) }
  }

  fun clearOutcome() {
    _uiState.update { it.copy(outcome = AuthActionOutcome.Idle) }
  }

  fun attemptSilentAutoSignIn(context: Context) {
    viewModelScope.launch { repository.attemptSilentGoogleSignIn(context) }
  }

  fun submitLogin() {
    val state = _uiState.value
    val emailCheck = FormValidators.validateEmail(state.loginEmail)
    val passwordCheck = FormValidators.validateLoginPassword(state.loginPassword)

    if (emailCheck is ValidationResult.Invalid || passwordCheck is ValidationResult.Invalid) {
      _uiState.update {
        it.copy(
          loginEmailError = (emailCheck as? ValidationResult.Invalid)?.message,
          loginPasswordError = (passwordCheck as? ValidationResult.Invalid)?.message,
          outcome = AuthActionOutcome.ValidationError("Please fix the highlighted login fields."),
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(outcome = AuthActionOutcome.Loading) }
      val result = repository.signInWithEmail(state.loginEmail.trim(), state.loginPassword)
      _uiState.update { it.copy(outcome = result) }
    }
  }

  fun submitRegistration() {
    val state = _uiState.value
    val userCheck = FormValidators.validateUsername(state.registerUsername)
    val emailCheck = FormValidators.validateEmail(state.registerEmail)
    val passCheck = FormValidators.validateRegistrationPassword(state.registerPassword)
    val confirmCheck =
      FormValidators.validatePasswordConfirmation(
        state.registerPassword,
        state.registerConfirmPassword,
      )

    if (
      userCheck is ValidationResult.Invalid ||
        emailCheck is ValidationResult.Invalid ||
        passCheck is ValidationResult.Invalid ||
        confirmCheck is ValidationResult.Invalid
    ) {
      _uiState.update {
        it.copy(
          registerUsernameError = (userCheck as? ValidationResult.Invalid)?.message,
          registerEmailError = (emailCheck as? ValidationResult.Invalid)?.message,
          registerPasswordError = (passCheck as? ValidationResult.Invalid)?.message,
          registerConfirmError = (confirmCheck as? ValidationResult.Invalid)?.message,
          outcome = AuthActionOutcome.ValidationError("Please fix the highlighted registration fields."),
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(outcome = AuthActionOutcome.Loading) }
      val result =
        repository.registerWithEmail(
          state.registerUsername.trim(),
          state.registerEmail.trim(),
          state.registerPassword,
        )
      _uiState.update { it.copy(outcome = result) }
    }
  }

  fun submitGoogleSignIn(context: Context? = null, onAuthenticated: () -> Unit = {}) {
    viewModelScope.launch {
      _uiState.update { it.copy(outcome = AuthActionOutcome.Loading) }
      val result = repository.signInWithGoogle(context)
      _uiState.update { it.copy(outcome = result) }
      if (result is AuthActionOutcome.Authenticated) {
        onAuthenticated()
      }
    }
  }

  fun submitForgotPassword() {
    val state = _uiState.value
    val emailCheck = FormValidators.validateEmail(state.forgotEmail)
    if (emailCheck is ValidationResult.Invalid) {
      _uiState.update {
        it.copy(
          forgotEmailError = emailCheck.message,
          outcome = AuthActionOutcome.ValidationError(emailCheck.message),
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(outcome = AuthActionOutcome.Loading) }
      val result = repository.sendPasswordReset(state.forgotEmail.trim())
      _uiState.update { it.copy(outcome = result) }
    }
  }

  fun resendEmailVerification() {
    viewModelScope.launch {
      _uiState.update { it.copy(outcome = AuthActionOutcome.Loading) }
      val result = repository.resendEmailVerification()
      _uiState.update { it.copy(outcome = result) }
    }
  }

  fun checkEmailVerification() {
    viewModelScope.launch {
      _uiState.update { it.copy(outcome = AuthActionOutcome.Loading) }
      val result = repository.checkEmailVerification()
      _uiState.update { it.copy(outcome = result) }
    }
  }

  fun enterGuestPreview(onReady: () -> Unit) {
    viewModelScope.launch {
      _uiState.update { it.copy(outcome = AuthActionOutcome.Loading) }
      val result = repository.enterGuestPreviewSession()
      _uiState.update { it.copy(outcome = result) }
      onReady()
    }
  }

  fun signOut(context: Context? = null, onComplete: () -> Unit = {}) {
    viewModelScope.launch {
      repository.signOutLocalSession(context)
      _uiState.update { it.copy(outcome = AuthActionOutcome.Idle, localAvatarUri = null) }
      onComplete()
    }
  }

  fun requestAccountDeletion(context: Context? = null, onDeletedLocal: () -> Unit = {}) {
    viewModelScope.launch {
      val result = repository.requestAccountDeletion(context)
      _uiState.update { it.copy(outcome = result) }
      if (result is AuthActionOutcome.Idle) {
        onDeletedLocal()
      }
    }
  }
}
