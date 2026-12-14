package com.example.features.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authentication.AuthActionOutcome
import com.example.authentication.AuthViewModel
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.TjPrimaryButton
import com.example.ui.components.TjSecondaryButton
import com.example.ui.components.TjSubScreenHeader

@Composable
fun GuestAccessScreen(
  authViewModel: AuthViewModel,
  onBack: () -> Unit,
  onEnterDashboardPreview: () -> Unit,
  onNavigateLogin: () -> Unit,
  onAuthenticated: () -> Unit = onEnterDashboardPreview,
  modifier: Modifier = Modifier,
) {
  val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  LaunchedEffect(uiState.outcome) {
    if (uiState.outcome is AuthActionOutcome.Authenticated) {
      onAuthenticated()
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_guest_access"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 600.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TjSubScreenHeader(
        title = "Guest Access",
        subtitle = "Temporary, least-privilege session architecture",
        onBack = onBack,
      )

      AuthOutcomeBanner(outcome = uiState.outcome, tagPrefix = "guest")

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          StatusPill(text = "TEMPORARY IDENTITY MODEL")
          Text(
            text = "No Sign-Up Required to Explore",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              "Guest mode opens the TJ🪾VPN app with local preview access and zero administrative or cloud server privileges. Sign in with Google at any time to sync your profile, devices, and live healthy servers from Firestore.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      HonestNoticeBanner(
        title = "Cloud Directory & Server Access",
        message =
          "Firestore server lists and device registration require Firebase Authentication, and WireGuard packet routing activates in Milestone 4 & 5.",
        isWarning = false,
      )

      TjPrimaryButton(
        text = "Continue to Dashboard Preview",
        onClick = { authViewModel.enterGuestPreview(onEnterDashboardPreview) },
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("guest_continue_button"),
      )

      TjSecondaryButton(
        text = "Continue with Google",
        onClick = { authViewModel.submitGoogleSignIn(context, onAuthenticated) },
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("guest_google_button"),
      )

      TextButton(
        onClick = onNavigateLogin,
        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("guest_signin_instead_button"),
      ) {
        Text("Sign In with Email Instead")
      }
    }
  }
}

@Composable
fun LoginScreen(
  authViewModel: AuthViewModel,
  onBack: () -> Unit,
  onNavigateForgotPassword: () -> Unit,
  onNavigateRegister: () -> Unit,
  onAuthenticated: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var passwordVisible by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(uiState.outcome) {
    if (uiState.outcome is AuthActionOutcome.Authenticated) {
      onAuthenticated()
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_login"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 600.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      TjSubScreenHeader(
        title = "Sign In",
        subtitle = "Access your TJ🪾VPN account",
        onBack = onBack,
      )

      AuthOutcomeBanner(outcome = uiState.outcome, tagPrefix = "login")

      OutlinedTextField(
        value = uiState.loginEmail,
        onValueChange = authViewModel::updateLoginEmail,
        label = { Text("Email address") },
        singleLine = true,
        isError = uiState.loginEmailError != null,
        supportingText = uiState.loginEmailError?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth().testTag("login_email_input"),
      )

      OutlinedTextField(
        value = uiState.loginPassword,
        onValueChange = authViewModel::updateLoginPassword,
        label = { Text("Password") },
        singleLine = true,
        isError = uiState.loginPasswordError != null,
        supportingText = uiState.loginPasswordError?.let { { Text(it) } },
        visualTransformation =
          if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
          IconButton(onClick = { passwordVisible = !passwordVisible }) {
            Icon(
              imageVector =
                if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
              contentDescription = if (passwordVisible) "Hide password" else "Show password",
            )
          }
        },
        modifier = Modifier.fillMaxWidth().testTag("login_password_input"),
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(
          onClick = onNavigateForgotPassword,
          modifier = Modifier.testTag("login_forgot_button"),
        ) {
          Text("Forgot Password?")
        }
      }

      TjPrimaryButton(
        text = "Sign In",
        onClick = authViewModel::submitLogin,
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("login_submit_button"),
      )

      TjSecondaryButton(
        text = "Sign in with Google",
        onClick = { authViewModel.submitGoogleSignIn(context, onAuthenticated) },
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("login_google_button"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("New to TJ🪾VPN?", style = MaterialTheme.typography.bodyMedium)
        TextButton(
          onClick = onNavigateRegister,
          modifier = Modifier.testTag("login_register_link"),
        ) {
          Text("Create Account")
        }
      }
    }
  }
}

@Composable
fun RegistrationScreen(
  authViewModel: AuthViewModel,
  onBack: () -> Unit,
  onNavigateLogin: () -> Unit,
  onNavigateEmailVerification: () -> Unit,
  onAuthenticated: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var showPassword by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(uiState.outcome) {
    if (uiState.outcome is AuthActionOutcome.Authenticated) {
      onAuthenticated()
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_registration"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 600.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      TjSubScreenHeader(
        title = "Create Account",
        subtitle = "Zero-trust identity setup",
        onBack = onBack,
      )

      AuthOutcomeBanner(outcome = uiState.outcome, tagPrefix = "register")

      OutlinedTextField(
        value = uiState.registerUsername,
        onValueChange = authViewModel::updateRegisterUsername,
        label = { Text("Username") },
        singleLine = true,
        isError = uiState.registerUsernameError != null,
        supportingText = uiState.registerUsernameError?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth().testTag("register_username_input"),
      )

      OutlinedTextField(
        value = uiState.registerEmail,
        onValueChange = authViewModel::updateRegisterEmail,
        label = { Text("Email address") },
        singleLine = true,
        isError = uiState.registerEmailError != null,
        supportingText = uiState.registerEmailError?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth().testTag("register_email_input"),
      )

      OutlinedTextField(
        value = uiState.registerPassword,
        onValueChange = authViewModel::updateRegisterPassword,
        label = { Text("Password (min 10 chars, upper/lower/digit)") },
        singleLine = true,
        isError = uiState.registerPasswordError != null,
        supportingText = uiState.registerPasswordError?.let { { Text(it) } },
        visualTransformation =
          if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
          IconButton(onClick = { showPassword = !showPassword }) {
            Icon(
              imageVector =
                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
              contentDescription = if (showPassword) "Hide password" else "Show password",
            )
          }
        },
        modifier = Modifier.fillMaxWidth().testTag("register_password_input"),
      )

      OutlinedTextField(
        value = uiState.registerConfirmPassword,
        onValueChange = authViewModel::updateRegisterConfirmPassword,
        label = { Text("Confirm Password") },
        singleLine = true,
        isError = uiState.registerConfirmError != null,
        supportingText = uiState.registerConfirmError?.let { { Text(it) } },
        visualTransformation =
          if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().testTag("register_confirm_input"),
      )

      TjPrimaryButton(
        text = "Create Account",
        onClick = authViewModel::submitRegistration,
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("register_submit_button"),
      )

      TjSecondaryButton(
        text = "Continue with Google",
        onClick = { authViewModel.submitGoogleSignIn(context, onAuthenticated) },
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("register_google_button"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        TextButton(
          onClick = onNavigateLogin,
          modifier = Modifier.testTag("register_login_link"),
        ) {
          Text("Already have an account?")
        }
        TextButton(
          onClick = onNavigateEmailVerification,
          modifier = Modifier.testTag("register_verify_preview_link"),
        ) {
          Text("Verification Status")
        }
      }
    }
  }
}

@Composable
fun ForgotPasswordScreen(
  authViewModel: AuthViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by authViewModel.uiState.collectAsStateWithLifecycle()

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_forgot_password"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 600.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TjSubScreenHeader(
        title = "Password Recovery",
        subtitle = "Reset instructions via Firebase Auth",
        onBack = onBack,
      )

      AuthOutcomeBanner(outcome = uiState.outcome, tagPrefix = "forgot")

      OutlinedTextField(
        value = uiState.forgotEmail,
        onValueChange = authViewModel::updateForgotEmail,
        label = { Text("Account Email") },
        singleLine = true,
        isError = uiState.forgotEmailError != null,
        supportingText = uiState.forgotEmailError?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth().testTag("forgot_email_input"),
      )

      TjPrimaryButton(
        text = "Send Recovery Email",
        onClick = authViewModel::submitForgotPassword,
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("forgot_submit_button"),
      )
    }
  }
}

@Composable
fun EmailVerificationScreen(
  authViewModel: AuthViewModel,
  onBack: () -> Unit,
  onContinuePreview: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by authViewModel.uiState.collectAsStateWithLifecycle()

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_email_verification"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 600.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TjSubScreenHeader(
        title = "Email Verification",
        subtitle = "Required for registered email accounts",
        onBack = onBack,
      )

      AuthOutcomeBanner(outcome = uiState.outcome, tagPrefix = "verify")

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Firebase Email Verification",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text =
              "Registered email accounts should confirm their verification link before requesting production WireGuard peer leases. Google Sign-In accounts are verified automatically.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      TjPrimaryButton(
        text = "Check Verification Status",
        onClick = authViewModel::checkEmailVerification,
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("verify_check_button"),
      )

      TjSecondaryButton(
        text = "Resend Verification Email",
        onClick = authViewModel::resendEmailVerification,
        enabled = uiState.outcome !is AuthActionOutcome.Loading,
        modifier = Modifier.testTag("verify_resend_button"),
      )

      TextButton(
        onClick = onContinuePreview,
        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("verify_skip_preview"),
      ) {
        Text("Return to Dashboard")
      }
    }
  }
}

@Composable
internal fun AuthOutcomeBanner(outcome: AuthActionOutcome, tagPrefix: String) {
  when (outcome) {
    is AuthActionOutcome.Loading -> {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().testTag("${tagPrefix}_loading_indicator")
      )
    }
    is AuthActionOutcome.Authenticated ->
      HonestNoticeBanner(
        title = "Account Connected",
        message = outcome.message ?: "Authenticated as ${outcome.session.displayName}.",
        isWarning = false,
        modifier = Modifier.testTag("${tagPrefix}_authenticated_notice"),
      )
    is AuthActionOutcome.SuccessMessage ->
      HonestNoticeBanner(
        title = "Success",
        message = outcome.message,
        isWarning = false,
        modifier = Modifier.testTag("${tagPrefix}_success_notice"),
      )
    is AuthActionOutcome.ProviderSetupRequired ->
      HonestNoticeBanner(
        title = "Firebase Provider Configuration",
        message = outcome.message,
        isWarning = true,
        modifier = Modifier.testTag("${tagPrefix}_provider_notice"),
      )
    is AuthActionOutcome.BackendUnavailable ->
      HonestNoticeBanner(
        title = "Firebase Auth Pending (Milestone 3)",
        message = outcome.message,
        isWarning = true,
        modifier = Modifier.testTag("${tagPrefix}_backend_notice"),
      )
    is AuthActionOutcome.ValidationError ->
      HonestNoticeBanner(
        title = "Check Input Fields",
        message = outcome.message,
        isWarning = true,
        modifier = Modifier.testTag("${tagPrefix}_validation_notice"),
      )
    is AuthActionOutcome.ErrorMessage ->
      HonestNoticeBanner(
        title = "Authentication Error",
        message = outcome.message,
        isWarning = true,
        modifier = Modifier.testTag("${tagPrefix}_error_notice"),
      )
    else -> Unit
  }
}
