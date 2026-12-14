package com.example.ui.foundation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.config.BrandMetadata
import com.example.domain.model.MilestoneStage
import com.example.domain.model.MilestoneStatus
import com.example.ui.components.StatusPill
import com.example.ui.components.TjTreeLogo
import com.example.vpn.DeviceSecurityCapabilities
import com.example.vpn.DeviceSecurityInspector

private val MilestoneRoadmap =
  listOf(
    MilestoneStage(
      1,
      "Project Inspection & Foundations",
      "Architecture, Android theme/icon/contracts, backend & admin shells",
      MilestoneStatus.COMPLETED,
    ),
    MilestoneStage(
      2,
      "UI, Navigation & Account System",
      "20 Android screens, Compose navigation & session architecture",
      MilestoneStatus.PLANNED,
    ),
    MilestoneStage(
      3,
      "Backend, Firebase & Server Catalogue",
      "Firebase Auth, Firestore schema, Node.js API & dynamic directory",
      MilestoneStatus.PLANNED,
    ),
    MilestoneStage(
      4,
      "First Genuine Linux WireGuard Server",
      "Real VPS WireGuard interface, firewall, NAT & DNS setup",
      MilestoneStatus.PLANNED,
    ),
    MilestoneStage(
      5,
      "Native Android VPN Engine",
      "VpnService, WireGuard tunnel, Keystore keys & live packet routing",
      MilestoneStatus.PLANNED,
    ),
    MilestoneStage(
      6,
      "Privacy & Advanced Security",
      "Kill switch, DNS/IPv6 leak protection, split tunneling",
      MilestoneStatus.PLANNED,
    ),
    MilestoneStage(
      7,
      "Admin Website & Monitoring",
      "13-section React admin control panel with real backend auth",
      MilestoneStatus.PLANNED,
    ),
  )

@Composable
fun FoundationScreen(
  isDarkTheme: Boolean,
  onToggleTheme: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val capabilities = remember(context) { DeviceSecurityInspector.inspect(context) }
  var visible by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) { visible = true }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors =
              listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                MaterialTheme.colorScheme.background,
              )
          )
        ),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 20.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item { Spacer(modifier = Modifier.height(8.dp)) }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            TjTreeLogo(size = 44.dp)
            Column {
              Text(
                text = BrandMetadata.DISPLAY_NAME,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
              )
              Text(
                text = "BY ${BrandMetadata.OWNER}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }

          IconButton(
            onClick = onToggleTheme,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag("theme_toggle_button"),
          ) {
            Icon(
              imageVector =
                if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
              contentDescription =
                if (isDarkTheme) "Switch to light theme" else "Switch to dark theme",
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }

      item {
        AnimatedVisibility(visible = visible, enter = fadeIn()) {
          HeroFoundationCard()
        }
      }

      item {
        DeviceCapabilitiesCard(capabilities = capabilities)
      }

      item {
        Text(
          text = "Development Milestones",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.padding(top = 4.dp),
        )
      }

      items(MilestoneRoadmap, key = { it.number }) { stage ->
        MilestoneRowCard(stage = stage)
      }

      item { Spacer(modifier = Modifier.height(24.dp)) }
    }
  }
}

@Composable
private fun HeroFoundationCard() {
  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(
          width = 1.dp,
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
          shape = MaterialTheme.shapes.large,
        )
        .testTag("hero_foundation_card"),
    shape = MaterialTheme.shapes.large,
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surface
      ),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      StatusPill(text = stringResource(R.string.milestone_1_badge))

      Text(
        text = stringResource(R.string.brand_slogan),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )

      Text(
        text = stringResource(R.string.foundation_subcopy),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.VerifiedUser,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = stringResource(R.string.foundation_no_simulation_notice),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun DeviceCapabilitiesCard(capabilities: DeviceSecurityCapabilities) {
  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(
          width = 1.dp,
          color = MaterialTheme.colorScheme.outline,
          shape = MaterialTheme.shapes.medium,
        )
        .testTag("device_capabilities_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Security,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "Device Security Inspection",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      CapabilityRow(
        label = "Android API Level",
        value = "API ${capabilities.androidApiLevel}",
      )
      CapabilityRow(
        label = "Android Keystore",
        value = if (capabilities.keystoreAvailable) "Available" else "Unavailable",
      )
      CapabilityRow(
        label = "Always-On VPN OS Support",
        value = if (capabilities.alwaysOnSettingsSupported) "Supported" else "Legacy",
      )
      CapabilityRow(
        label = "Tunnel Engine Status",
        value = "Staged for Milestone 5",
      )
    }
  }
}

@Composable
private fun CapabilityRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.Medium,
    )
  }
}

@Composable
private fun MilestoneRowCard(stage: MilestoneStage) {
  val isDone = stage.status == MilestoneStatus.COMPLETED
  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(
          width = 1.dp,
          color =
            if (isDone) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outline,
          shape = MaterialTheme.shapes.medium,
        )
        .testTag("milestone_card_${stage.number}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector =
          if (isDone) Icons.Rounded.CheckCircle
          else if (stage.number == 5) Icons.Rounded.Lock
          else Icons.Rounded.Schedule,
        contentDescription = null,
        tint =
          if (isDone) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "Milestone ${stage.number} — ${stage.title}",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = stage.summary,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
