package com.example.features.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authentication.AuthActionOutcome
import com.example.authentication.AuthViewModel
import com.example.core.config.BrandMetadata
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.TjPrimaryButton
import com.example.ui.components.TjSecondaryButton
import com.example.ui.components.TjSubScreenHeader
import com.example.ui.components.TjTreeLogo
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
  onFinished: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val alpha = remember { Animatable(0f) }

  LaunchedEffect(Unit) {
    alpha.animateTo(1f, animationSpec = tween(450))
    delay(1100)
    onFinished()
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              MaterialTheme.colorScheme.background,
              MaterialTheme.colorScheme.surface,
              MaterialTheme.colorScheme.background,
            )
          )
        )
        .padding(24.dp)
        .testTag("screen_splash"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.alpha(alpha.value).widthIn(max = 420.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TjTreeLogo(size = 96.dp)
      Text(
        text = BrandMetadata.DISPLAY_NAME,
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = BrandMetadata.SLOGAN,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      StatusPill(text = "BY ${BrandMetadata.OWNER}")
      Spacer(modifier = Modifier.height(12.dp))
      TextButton(
        onClick = onFinished,
        modifier = Modifier.testTag("splash_continue_button"),
      ) {
        Text("Continue")
      }
    }
  }
}

@Composable
fun WelcomeScreen(
  onGetStarted: () -> Unit,
  onExploreGuest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_welcome"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 600.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp, vertical = 20.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        TjTreeLogo(size = 48.dp)
        Column {
          Text(
            text = BrandMetadata.DISPLAY_NAME,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "TOR JANAN PRIVACY NETWORK",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }

      Text(
        text = BrandMetadata.SLOGAN,
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.onBackground,
      )

      Text(
        text =
          "Built around authentic WireGuard cryptography, hardware-backed device keys, and transparent infrastructure with zero fake metrics.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      WelcomeFeatureCard(
        icon = Icons.Rounded.Key,
        title = "Device-Side Key Custody",
        detail = "Your WireGuard private keys never leave your Android device.",
      )
      WelcomeFeatureCard(
        icon = Icons.Rounded.Shield,
        title = "Genuine WireGuard Protocol",
        detail = "Modern ChaCha20-Poly1305 & X25519 transport staged for Milestone 5.",
      )
      WelcomeFeatureCard(
        icon = Icons.Rounded.Public,
        title = "Honest Global Directory",
        detail = "Only real, live servers are shown — zero simulated locations or speeds.",
      )

      Spacer(modifier = Modifier.height(8.dp))

      TjPrimaryButton(
        text = "Get Started",
        onClick = onGetStarted,
        modifier = Modifier.testTag("welcome_get_started_button"),
      )

      TjSecondaryButton(
        text = "Preview as Guest",
        onClick = onExploreGuest,
        modifier = Modifier.testTag("welcome_guest_button"),
      )
    }
  }
}

@Composable
private fun WelcomeFeatureCard(icon: ImageVector, title: String, detail: String) {
  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = detail,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
fun AccountSelectionScreen(
  authViewModel: AuthViewModel,
  onBack: () -> Unit,
  onNavigateLogin: () -> Unit,
  onNavigateRegister: () -> Unit,
  onNavigateGuest: () -> Unit,
  onAuthenticated: () -> Unit = {},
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
        .testTag("screen_account_selection"),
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
        title = "Choose Access Mode",
        subtitle = "Sign in, register, or preview guest access",
        onBack = onBack,
      )

      when (val outcome = uiState.outcome) {
        is AuthActionOutcome.Loading -> {
          LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().testTag("account_selection_loading_indicator")
          )
        }
        is AuthActionOutcome.BackendUnavailable -> {
          HonestNoticeBanner(
            title = "Authentication Staged for Milestone 3",
            message = outcome.message,
            isWarning = true,
            modifier = Modifier.testTag("account_selection_backend_notice"),
          )
        }
        is AuthActionOutcome.ProviderSetupRequired -> {
          HonestNoticeBanner(
            title = "Firebase Provider Configuration",
            message = outcome.message,
            isWarning = true,
            modifier = Modifier.testTag("account_selection_provider_notice"),
          )
        }
        is AuthActionOutcome.ErrorMessage -> {
          HonestNoticeBanner(
            title = "Sign-In Failed",
            message = outcome.message,
            isWarning = true,
            modifier = Modifier.testTag("account_selection_error_notice"),
          )
        }
        is AuthActionOutcome.Authenticated -> {
          HonestNoticeBanner(
            title = "Signed In",
            message = outcome.message ?: "Authenticated as ${outcome.session.displayName}.",
            isWarning = false,
            modifier = Modifier.testTag("account_selection_authenticated_notice"),
          )
        }
        else -> Unit
      }

      AccountOptionCard(
        icon = Icons.Rounded.Email,
        title = "Sign In with Email",
        subtitle = "Existing TJ🪾VPN accounts",
        tag = "select_email_login",
        onClick = onNavigateLogin,
      )
      AccountOptionCard(
        icon = Icons.Rounded.PersonAdd,
        title = "Create New Account",
        subtitle = "Register with username & strong password",
        tag = "select_register",
        onClick = onNavigateRegister,
      )
      AccountOptionCard(
        icon = Icons.Rounded.AccountCircle,
        title = "Continue with Google",
        subtitle = "Credential Manager one-tap Firebase Sign-In",
        tag = "select_google_signin",
        onClick = { authViewModel.submitGoogleSignIn(context, onAuthenticated) },
      )
      AccountOptionCard(
        icon = Icons.Rounded.Lock,
        title = "Continue as Guest",
        subtitle = "Temporary identity with least-privilege access",
        tag = "select_guest_access",
        onClick = onNavigateGuest,
      )
    }
  }
}

@Composable
private fun AccountOptionCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  tag: String,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
        .testTag(tag),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Row(
      modifier = Modifier.padding(18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
