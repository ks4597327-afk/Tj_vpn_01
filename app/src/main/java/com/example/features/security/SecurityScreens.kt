package com.example.features.security

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.FeatureAvailabilityStatus
import com.example.domain.model.SecurityFeatureItem
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.TjSecondaryButton
import com.example.ui.components.TjSubScreenHeader
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralAlert
import com.example.ui.viewmodel.TjVpnMainViewModel
import kotlin.math.roundToInt

@Composable
fun SecurityCenterScreen(
  viewModel: TjVpnMainViewModel,
  onOpenProtocolSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) { viewModel.inspectDevice(context) }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_security_center"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 640.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Security Center",
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = "Honest device-level capability and milestone readiness status",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Card(
        onClick = onOpenProtocolSettings,
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), MaterialTheme.shapes.medium)
            .testTag("security_open_protocol_button"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "VPN Protocol Settings",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "WireGuard • MTU ${uiState.wireGuardMtu} • Keepalive ${uiState.wireGuardKeepaliveSec}s",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      uiState.securityFeatures.forEach { feature ->
        SecurityFeatureCard(
          feature = feature,
          onOpenOsVpnSettings = {
            runCatching {
              context.startActivity(
                Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              )
            }
          },
        )
      }

      HonestNoticeBanner(
        title = "Zero Fake Switches",
        message =
          "Protections marked 'Waiting for Implementation' have their switches locked until Milestones 5–6 wire real VpnService routing and leak enforcement.",
        isWarning = false,
      )
    }
  }
}

@Composable
private fun SecurityFeatureCard(
  feature: SecurityFeatureItem,
  onOpenOsVpnSettings: () -> Unit,
) {
  val accent =
    when (feature.status) {
      FeatureAvailabilityStatus.AVAILABLE -> MaterialTheme.colorScheme.primary
      FeatureAvailabilityStatus.WAITING_IMPLEMENTATION -> AmberWarning
      FeatureAvailabilityStatus.NOT_SUPPORTED -> CoralAlert
    }

  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
        .testTag("security_feature_${feature.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        StatusPill(text = "${feature.status.label} • ${feature.targetMilestone}", accentColor = accent)
        Switch(
          checked = feature.enabled,
          onCheckedChange = null,
          enabled = false,
        )
      }
      Text(text = feature.title, style = MaterialTheme.typography.titleMedium)
      Text(
        text = feature.description,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (feature.osSettingActionAvailable) {
        TjSecondaryButton(
          text = "Open Android VPN Settings",
          onClick = onOpenOsVpnSettings,
          modifier = Modifier.testTag("open_os_vpn_settings_button"),
        )
      }
    }
  }
}

@Composable
fun VpnProtocolSettingsScreen(
  viewModel: TjVpnMainViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_protocol_settings"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 640.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TjSubScreenHeader(
        title = "VPN Protocol Settings",
        subtitle = "WireGuard cryptographic transport configuration",
        onBack = onBack,
      )

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("WireGuard (Active Standard)", style = MaterialTheme.typography.titleMedium)
          }
          Text(
            text = "Key Exchange: Curve25519 • Cipher: ChaCha20-Poly1305 • Auth: BLAKE2s",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text =
              "Legacy protocols with weak cryptography (PPTP, L2TP) are intentionally excluded.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Staged MTU: ${uiState.wireGuardMtu} bytes",
            style = MaterialTheme.typography.titleMedium,
          )
          Slider(
            value = uiState.wireGuardMtu.toFloat(),
            onValueChange = { viewModel.updateWireGuardMtu(it.roundToInt()) },
            valueRange = 1280f..1480f,
          )
          Text(
            text = "Persistent Keepalive: ${uiState.wireGuardKeepaliveSec} seconds",
            style = MaterialTheme.typography.titleMedium,
          )
          Slider(
            value = uiState.wireGuardKeepaliveSec.toFloat(),
            onValueChange = { viewModel.updateWireGuardKeepalive(it.roundToInt()) },
            valueRange = 15f..60f,
          )
        }
      }
    }
  }
}
