package com.example.features.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.config.BrandMetadata
import com.example.data.ServerCatalogueState
import com.example.domain.model.FeatureAvailabilityStatus
import com.example.domain.model.VpnConnectionState
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.TjTreeGlobe
import com.example.ui.components.TjTreeLogo
import com.example.ui.theme.AmberWarning
import com.example.ui.viewmodel.TjVpnMainViewModel

@Composable
fun MainVpnDashboardScreen(
  viewModel: TjVpnMainViewModel,
  isDarkTheme: Boolean,
  onToggleTheme: () -> Unit,
  onOpenLocations: () -> Unit,
  onOpenWorldMap: () -> Unit,
  onOpenSecurity: () -> Unit,
  onOpenProfile: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
  val catalogueState by viewModel.catalogueState.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) { viewModel.inspectDevice(context) }

  val provisionedCount = (catalogueState as? ServerCatalogueState.Ready)?.servers?.size ?: 0
  val selectedServerText =
    uiState.selectedServer?.let { "${it.city}, ${it.countryName} (${it.countryCode})" }
      ?: if (provisionedCount == 0) "None (No live nodes provisioned)" else "None selected"

  val pulse = rememberInfiniteTransition(label = "connect_pulse")
  val ringScale by
    pulse.animateFloat(
      initialValue = 1.0f,
      targetValue = 1.05f,
      animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
      label = "ring_scale",
    )

  val availableSecurityCount =
    uiState.securityFeatures.count { it.status == FeatureAvailabilityStatus.AVAILABLE }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              MaterialTheme.colorScheme.background,
              MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
              MaterialTheme.colorScheme.background,
            )
          )
        )
        .testTag("screen_dashboard"),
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
      // Header bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          TjTreeLogo(size = 38.dp)
          Column {
            Text(
              text = BrandMetadata.DISPLAY_NAME,
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = "DISCONNECTED • NO ACTIVE TUNNEL",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          IconButton(
            onClick = onToggleTheme,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag("dashboard_theme_toggle"),
          ) {
            Icon(
              imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
              contentDescription = "Toggle theme",
            )
          }
          IconButton(
            onClick = onOpenSettings,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag("dashboard_settings_button"),
          ) {
            Icon(imageVector = Icons.Outlined.Settings, contentDescription = "Settings and Help")
          }
          IconButton(
            onClick = onOpenProfile,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag("dashboard_profile_button"),
          ) {
            Icon(imageVector = Icons.Rounded.Person, contentDescription = "Profile")
          }
        }
      }

      // Central Globe & Animated Connect Button
      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          StatusPill(
            text =
              if (connectionState is VpnConnectionState.Error) "ENGINE STAGED FOR MILESTONE 5"
              else "DISCONNECTED",
            accentColor =
              if (connectionState is VpnConnectionState.Error) AmberWarning
              else MaterialTheme.colorScheme.primary,
          )

          Box(contentAlignment = Alignment.Center) {
            TjTreeGlobe(size = 200.dp)
          }

          Button(
            onClick = viewModel::onConnectTapped,
            modifier =
              Modifier.scale(ringScale)
                .fillMaxWidth()
                .height(58.dp)
                .testTag("dashboard_connect_button"),
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
          ) {
            Icon(
              imageVector = Icons.Rounded.PowerSettingsNew,
              contentDescription = null,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.size(10.dp))
            Text("Connect VPN", style = MaterialTheme.typography.titleMedium)
          }

          AnimatedVisibility(visible = uiState.stagedNotice != null) {
            HonestNoticeBanner(
              title = "Tunnel Engine Staged",
              message =
                uiState.stagedNotice ?: "VPN engine not yet connected — coming in Milestone 5",
              isWarning = true,
              modifier = Modifier.testTag("dashboard_staged_notice"),
            )
          }
        }
      }

      // Quick Connect + Country Selection actions
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        ActionTile(
          icon = Icons.Rounded.Bolt,
          title = "Quick Connect",
          subtitle = "Awaits Milestone 4/5",
          tag = "dashboard_quick_connect",
          onClick = viewModel::onConnectTapped,
          modifier = Modifier.weight(1f),
        )
        ActionTile(
          icon = Icons.Rounded.Public,
          title = "Countries",
          subtitle = "$provisionedCount provisioned nodes",
          tag = "dashboard_country_select",
          onClick = onOpenLocations,
          modifier = Modifier.weight(1f),
        )
      }

      // Selected server & public IP (honest disconnected state)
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
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Session Telemetry",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(
              onClick = onOpenWorldMap,
              modifier = Modifier.testTag("dashboard_world_map_link"),
            ) {
              Text("World Map")
            }
          }

          TelemetryRow(Icons.Rounded.Language, "Selected Server", selectedServerText)
          TelemetryRow(Icons.Rounded.Wifi, "Public IP", "Unavailable (Disconnected)")
          TelemetryRow(Icons.Rounded.Timer, "Connection Duration", "00:00:00")
          TelemetryRow(Icons.Rounded.Bolt, "Upload / Download", "-- B/s ↑  •  -- B/s ↓")
        }
      }

      // Security status card
      Card(
        onClick = onOpenSecurity,
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
            .testTag("dashboard_security_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Security,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Security Center",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "$availableSecurityCount device security capabilities verified • Tap to review",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}

@Composable
private fun ActionTile(
  icon: ImageVector,
  title: String,
  subtitle: String,
  tag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    onClick = onClick,
    modifier =
      modifier
        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
        .testTag(tag),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Text(text = title, style = MaterialTheme.typography.titleMedium)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun TelemetryRow(icon: ImageVector, label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}
