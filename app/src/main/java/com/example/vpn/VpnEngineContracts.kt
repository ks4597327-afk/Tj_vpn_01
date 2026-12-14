package com.example.vpn

import android.content.Context
import android.net.VpnService
import android.os.Build
import com.example.domain.model.SecuritySettings
import com.example.domain.model.ServerNode
import com.example.domain.model.VpnConnectionState
import java.security.KeyStore
import kotlinx.coroutines.flow.StateFlow

/**
 * Contract for the genuine WireGuard Android tunnel implementation to be wired in Milestone 5.
 * Implementations must never simulate connectivity or transmit private keys off-device.
 */
interface VpnTunnelController {
  val connectionState: StateFlow<VpnConnectionState>

  suspend fun connect(server: ServerNode, settings: SecuritySettings): Result<Unit>

  suspend fun disconnect(): Result<Unit>
}

data class DeviceSecurityCapabilities(
  val androidApiLevel: Int,
  val keystoreAvailable: Boolean,
  val vpnPermissionRequired: Boolean,
  val alwaysOnSettingsSupported: Boolean,
)

/**
 * Inspects real Android security capabilities on the active device without simulating tunnels
 * or storing mock cryptographic keys.
 */
object DeviceSecurityInspector {
  fun inspect(context: Context): DeviceSecurityCapabilities {
    val keystoreAvailable =
      runCatching {
          val ks = KeyStore.getInstance("AndroidKeyStore")
          ks.load(null)
          true
        }
        .getOrDefault(false)

    val prepareIntent = runCatching { VpnService.prepare(context) }.getOrNull()

    return DeviceSecurityCapabilities(
      androidApiLevel = Build.VERSION.SDK_INT,
      keystoreAvailable = keystoreAvailable,
      vpnPermissionRequired = prepareIntent != null,
      alwaysOnSettingsSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N,
    )
  }
}
