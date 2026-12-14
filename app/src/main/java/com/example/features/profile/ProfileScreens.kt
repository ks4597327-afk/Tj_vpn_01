package com.example.features.profile

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authentication.AuthActionOutcome
import com.example.authentication.AuthViewModel
import com.example.core.config.BrandMetadata
import com.example.domain.model.AccountTier
import com.example.features.auth.AuthOutcomeBanner
import com.example.ui.components.EmptyCatalogueCard
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.TjPrimaryButton
import com.example.ui.components.TjSecondaryButton
import com.example.ui.components.TjSubScreenHeader
import com.example.ui.theme.CoralAlert
import com.example.ui.viewmodel.TjVpnMainViewModel

@Composable
fun UserProfileScreen(
  authViewModel: AuthViewModel,
  onOpenAccountSelection: () -> Unit,
  onOpenSubscriptions: () -> Unit,
  onOpenDevices: () -> Unit,
  onOpenSettingsAndHelp: () -> Unit,
  onLoggedOut: () -> Unit,
  mainViewModel: TjVpnMainViewModel? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val session by authViewModel.currentSession.collectAsStateWithLifecycle()
  val authState by authViewModel.uiState.collectAsStateWithLifecycle()
  val mainState = mainViewModel?.uiState?.collectAsStateWithLifecycle()?.value
  var showLogoutDialog by rememberSaveable { mutableStateOf(false) }
  var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
  var showEditNameDialog by rememberSaveable { mutableStateOf(false) }
  var editedName by rememberSaveable { mutableStateOf("") }

  val cloudProfile = mainState?.userProfile
  val cloudSub = mainState?.subscription
  val resolvedName = cloudProfile?.username?.takeIf { it.isNotBlank() } ?: session?.displayName ?: "Not Signed In"
  val resolvedEmail = cloudProfile?.email ?: session?.email
  val resolvedTier =
    cloudProfile?.toAccountTier()
      ?: when (cloudSub?.plan?.uppercase()) {
        "PREMIUM" -> AccountTier.PREMIUM
        "GUEST" -> AccountTier.GUEST
        "FREE" -> AccountTier.FREE
        else -> session?.tier
      }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
      onResult = { uri -> authViewModel.updateLocalAvatarUri(uri?.toString()) },
    )

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_user_profile"),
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
        text = "Account & Profile",
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
      )

      AuthOutcomeBanner(outcome = authState.outcome, tagPrefix = "profile")

      if (mainState?.actionStatusMessage != null) {
        HonestNoticeBanner(
          title = "Profile Updated",
          message = mainState.actionStatusMessage,
          isWarning = false,
        )
      }

      if (mainState?.firestoreErrorMessage != null) {
        HonestNoticeBanner(
          title = "Cloud Sync Warning",
          message = mainState.firestoreErrorMessage,
          isWarning = true,
        )
      }

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier =
                Modifier.size(64.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = "User avatar",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
              )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = resolvedName,
                  style = MaterialTheme.typography.titleLarge,
                )
                if (session != null && session?.uid != TjVpnMainViewModel.LOCAL_PREVIEW_UID && mainViewModel != null) {
                  IconButton(
                    onClick = {
                      editedName = resolvedName
                      showEditNameDialog = true
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("profile_edit_name_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Edit,
                      contentDescription = "Edit display name",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
              if (!resolvedEmail.isNullOrBlank()) {
                Text(
                  text = resolvedEmail,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = "ID: ${session?.accountId ?: "Not Signed In"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                  text =
                    when (resolvedTier) {
                      AccountTier.GUEST -> "GUEST PREVIEW"
                      AccountTier.FREE -> "FREE TIER"
                      AccountTier.PREMIUM -> "PREMIUM TIER"
                      null -> "UNAUTHENTICATED"
                    }
                )
                if (session != null && session?.isGuest == false) {
                  StatusPill(text = if (session?.emailVerified == true) "VERIFIED" else "UNVERIFIED")
                }
              }
            }
            IconButton(
              onClick = {
                photoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              },
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.surfaceVariant)
                  .testTag("profile_pick_photo_button"),
            ) {
              Icon(Icons.Rounded.PhotoCamera, contentDescription = "Select profile photo")
            }
          }

          if (authState.localAvatarUri != null) {
            Text(
              text = "Local photo selected on this device.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      if (session == null || session?.isGuest == true) {
        TjPrimaryButton(
          text = "Sign In or Upgrade Account",
          onClick = onOpenAccountSelection,
          modifier = Modifier.testTag("profile_open_auth_button"),
        )
      }

      ProfileActionRow(
        icon = Icons.Rounded.CreditCard,
        title = "Subscription Plans",
        subtitle =
          if (cloudSub != null) "Current: ${cloudSub.plan} (${cloudSub.status})"
          else "Compare Guest, Free, and Premium tiers",
        tag = "profile_subscriptions_button",
        onClick = onOpenSubscriptions,
      )
      ProfileActionRow(
        icon = Icons.Rounded.Devices,
        title = "Device Management",
        subtitle =
          if (mainState != null && mainState.registeredDevices.isNotEmpty())
            "${mainState.registeredDevices.size} registered hardware device(s)"
          else "Active hardware & registered VPN peers",
        tag = "profile_devices_button",
        onClick = onOpenDevices,
      )
      ProfileActionRow(
        icon = Icons.Rounded.Settings,
        title = "Settings & Help Center",
        subtitle = "Theme, notifications, OS VPN shortcut & FAQs",
        tag = "profile_settings_help_button",
        onClick = onOpenSettingsAndHelp,
      )

      if (session != null) {
        TjSecondaryButton(
          text = "Sign Out",
          onClick = { showLogoutDialog = true },
          modifier = Modifier.testTag("profile_logout_button"),
        )
      }

      TextButton(
        onClick = { showDeleteDialog = true },
        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("profile_delete_button"),
      ) {
        Icon(
          Icons.Rounded.DeleteForever,
          contentDescription = null,
          tint = CoralAlert,
          modifier = Modifier.size(18.dp),
        )
        Text(text = " Delete Account", color = CoralAlert)
      }
    }
  }

  if (showEditNameDialog && mainViewModel != null) {
    AlertDialog(
      onDismissRequest = { showEditNameDialog = false },
      title = { Text("Update Username") },
      text = {
        OutlinedTextField(
          value = editedName,
          onValueChange = { editedName = it },
          label = { Text("Display Name (2-40 chars)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("profile_edit_name_input"),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showEditNameDialog = false
            mainViewModel.updateDisplayName(editedName)
          },
          modifier = Modifier.testTag("confirm_edit_name_button"),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showEditNameDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showLogoutDialog) {
    AlertDialog(
      onDismissRequest = { showLogoutDialog = false },
      icon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null) },
      title = { Text("Sign Out?") },
      text = { Text("Signs out of Firebase Auth and clears local credential state on this device.") },
      confirmButton = {
        TextButton(
          onClick = {
            showLogoutDialog = false
            authViewModel.signOut(context, onLoggedOut)
          },
          modifier = Modifier.testTag("confirm_logout_button"),
        ) {
          Text("Sign Out")
        }
      },
      dismissButton = {
        TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showDeleteDialog) {
    AlertDialog(
      onDismissRequest = { showDeleteDialog = false },
      icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = CoralAlert) },
      title = { Text("Delete Account?") },
      text = {
        Text(
          "Deletes your Firebase Auth account and clears local credential state. Recent Google sign-in may be required for security."
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showDeleteDialog = false
            authViewModel.requestAccountDeletion(context, onLoggedOut)
          },
          modifier = Modifier.testTag("confirm_delete_button"),
        ) {
          Text("Confirm", color = CoralAlert)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun ProfileActionRow(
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
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Column(modifier = Modifier.weight(1f)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
fun SubscriptionPlansScreen(
  viewModel: TjVpnMainViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  var billingNotice by rememberSaveable { mutableStateOf<String?>(null) }
  val activePlan = uiState.subscription?.plan?.uppercase() ?: uiState.userProfile?.accountType?.uppercase()

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_subscription_plans"),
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
      TjSubScreenHeader(
        title = "Subscription Plans",
        subtitle = "Server-enforced access tiers",
        onBack = onBack,
      )

      if (uiState.subscription != null) {
        val sub = uiState.subscription!!
        HonestNoticeBanner(
          title = "Active Firestore Plan: ${sub.plan}",
          message = "Status: ${sub.status} • Provider: ${sub.provider}. Upgrades are validated server-side.",
          isWarning = false,
        )
      }

      if (billingNotice != null) {
        HonestNoticeBanner(
          title = "Subscription Verification",
          message = billingNotice.orEmpty(),
          isWarning = true,
        )
      }

      viewModel.subscriptionPlans.forEach { plan ->
        val isCurrent = activePlan == plan.tier.name
        Card(
          modifier =
            Modifier.fillMaxWidth()
              .border(
                1.dp,
                if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                MaterialTheme.shapes.large,
              ),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(text = plan.title, style = MaterialTheme.typography.titleLarge)
              StatusPill(text = if (isCurrent) "ACTIVE • ${plan.priceLabel}" else plan.priceLabel)
            }
            Text(
              text = "${plan.subtitle} • ${plan.maxDevices}",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            plan.highlights.forEach { bullet ->
              Text(text = "• $bullet", style = MaterialTheme.typography.bodyMedium)
            }
            TjSecondaryButton(
              text = if (isCurrent) "Current Plan" else "Select ${plan.title}",
              enabled = !isCurrent,
              onClick = {
                billingNotice =
                  "Paid Google Play Billing verification deploys in Milestone 8. Admins can grant Premium access via the Admin Website."
              },
            )
          }
        }
      }
    }
  }
}

@Composable
fun DeviceManagementScreen(
  viewModel: TjVpnMainViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val currentDevice = remember { viewModel.currentDevicePreviewRecord() }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_device_management"),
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
      TjSubScreenHeader(
        title = "Device Management",
        subtitle = "Per-device Firestore & WireGuard identity",
        onBack = onBack,
      )

      if (uiState.actionStatusMessage != null) {
        HonestNoticeBanner(
          title = "Device Sync",
          message = uiState.actionStatusMessage!!,
          isWarning = false,
        )
      }

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), MaterialTheme.shapes.medium),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          StatusPill(text = "THIS DEVICE")
          Text(text = currentDevice.deviceName, style = MaterialTheme.typography.titleMedium)
          Text(
            text = currentDevice.osVersion,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "WireGuard Public Key: Generates on device in Milestone 5",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          TjSecondaryButton(
            text = "Register / Refresh This Device in Cloud",
            onClick = viewModel::registerCurrentDevice,
            enabled = !uiState.isMutatingProfileOrDevice,
            modifier = Modifier.testTag("device_register_button"),
          )
        }
      }

      if (uiState.registeredDevices.isEmpty()) {
        EmptyCatalogueCard(
          icon = Icons.Rounded.Devices,
          title = "No Cloud-Registered Devices Yet",
          description =
            "Sign in with Firebase and tap 'Register / Refresh This Device in Cloud' to persist this hardware entry in Firestore.",
        )
      } else {
        uiState.registeredDevices.forEach { dev ->
          Card(
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                .testTag("device_row_${dev.deviceId}"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Row(
              modifier = Modifier.padding(16.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(text = dev.deviceName, style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "${dev.osVersion} • ID: ${dev.deviceId}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (dev.isCurrentDevice) {
                  StatusPill(text = "CURRENT HARDWARE")
                }
              }
              IconButton(
                onClick = { viewModel.deleteRegisteredDevice(dev.deviceId) },
                enabled = !uiState.isMutatingProfileOrDevice,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_device_${dev.deviceId}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Delete,
                  contentDescription = "Remove device",
                  tint = CoralAlert,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun SettingsAndHelpScreen(
  viewModel: TjVpnMainViewModel,
  isDarkTheme: Boolean,
  onToggleTheme: (Boolean) -> Unit,
  notificationsEnabled: Boolean,
  onToggleNotifications: (Boolean) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_settings_help"),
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
      TjSubScreenHeader(
        title = "Settings & Help Center",
        subtitle = "${BrandMetadata.DISPLAY_NAME} • ${BrandMetadata.OWNER}",
        onBack = onBack,
      )

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text("Dark Mode", style = MaterialTheme.typography.titleMedium)
              Text(
                "Deep Black & Emerald Green palette",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = isDarkTheme,
              onCheckedChange = onToggleTheme,
              modifier = Modifier.testTag("settings_dark_mode_switch"),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text("Status Notifications", style = MaterialTheme.typography.titleMedium)
              Text(
                "Foreground tunnel & security alerts",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = notificationsEnabled,
              onCheckedChange = onToggleNotifications,
              modifier = Modifier.testTag("settings_notifications_switch"),
            )
          }

          TjSecondaryButton(
            text = "Open System VPN Settings",
            onClick = {
              runCatching {
                context.startActivity(
                  Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
              }
            },
          )
        }
      }

      Text(
        text = "Help Center & Privacy FAQs",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )

      viewModel.helpFaqs.forEach { faq ->
        var expanded by rememberSaveable { mutableStateOf(false) }
        Card(
          onClick = { expanded = !expanded },
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
              .testTag("faq_${faq.id}"),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = faq.question,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
              )
              Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse answer" else "Expand answer",
              )
            }
            if (expanded) {
              Text(
                text = faq.answer,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}
