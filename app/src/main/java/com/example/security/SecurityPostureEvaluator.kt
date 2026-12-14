package com.example.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.example.domain.model.DiagnosticCheckItem
import com.example.domain.model.FeatureAvailabilityStatus
import com.example.domain.model.SecurityFeatureItem
import com.example.vpn.DeviceSecurityInspector

object SecurityPostureEvaluator {
  fun buildSecurityFeatures(context: Context): List<SecurityFeatureItem> {
    val capabilities = DeviceSecurityInspector.inspect(context)

    return listOf(
      SecurityFeatureItem(
        id = "always_on_vpn",
        title = "Android Always-On & Block Connections Without VPN",
        description =
          "OS-enforced system kill switch available in Android Settings > Network & Internet > VPN once a VPN profile is active.",
        status =
          if (capabilities.alwaysOnSettingsSupported) FeatureAvailabilityStatus.AVAILABLE
          else FeatureAvailabilityStatus.NOT_SUPPORTED,
        targetMilestone = "OS Native",
        enabled = capabilities.alwaysOnSettingsSupported,
        osSettingActionAvailable = capabilities.alwaysOnSettingsSupported,
      ),
      SecurityFeatureItem(
        id = "android_keystore",
        title = "Android Keystore Hardware Protection",
        description =
          "Device-side WireGuard X25519 keys will be protected using Android Keystore so private keys never leave this device.",
        status =
          if (capabilities.keystoreAvailable) FeatureAvailabilityStatus.AVAILABLE
          else FeatureAvailabilityStatus.NOT_SUPPORTED,
        targetMilestone = "Milestone 1 / 5",
        enabled = capabilities.keystoreAvailable,
      ),
      SecurityFeatureItem(
        id = "in_app_kill_switch",
        title = "In-App Connection Guard & Auto-Reconnect",
        description =
          "Detects dropped tunnels and holds local routing safely until WireGuard re-establishes.",
        status = FeatureAvailabilityStatus.WAITING_IMPLEMENTATION,
        targetMilestone = "Milestone 6",
        enabled = false,
      ),
      SecurityFeatureItem(
        id = "dns_leak_protection",
        title = "DNS Leak Protection & Secure DNS",
        description =
          "Routes all DNS queries through the encrypted WireGuard tunnel to the VPS secure resolver.",
        status = FeatureAvailabilityStatus.WAITING_IMPLEMENTATION,
        targetMilestone = "Milestone 5 / 6",
        enabled = false,
      ),
      SecurityFeatureItem(
        id = "ipv6_leak_protection",
        title = "IPv6 Leak Protection",
        description =
          "Routes or blocks IPv6 traffic explicitly inside VpnService to prevent dual-stack bypass.",
        status = FeatureAvailabilityStatus.WAITING_IMPLEMENTATION,
        targetMilestone = "Milestone 6",
        enabled = false,
      ),
      SecurityFeatureItem(
        id = "split_tunneling",
        title = "Per-App Split Tunneling",
        description =
          "Choose trusted apps to bypass the VPN tunnel using VpnService.Builder.addDisallowedApplication.",
        status = FeatureAvailabilityStatus.WAITING_IMPLEMENTATION,
        targetMilestone = "Milestone 6",
        enabled = false,
      ),
    )
  }

  fun runLocalDiagnostics(context: Context): List<DiagnosticCheckItem> {
    val capabilities = DeviceSecurityInspector.inspect(context)
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val activeNetwork = cm?.activeNetwork
    val networkCaps = activeNetwork?.let { cm.getNetworkCapabilities(it) }

    val transportLabel =
      when {
        networkCaps == null -> "Offline / No Active Network"
        networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
        networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        else -> "Other Transport"
      }

    val hasInternet =
      networkCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    val hasVpnTransport =
      networkCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

    return listOf(
      DiagnosticCheckItem(
        id = "network_transport",
        title = "Active Network Transport",
        value = transportLabel,
        detail = if (hasInternet) "Internet capability detected by Android ConnectivityManager." else "No active internet transport reported.",
        isHealthy = hasInternet,
      ),
      DiagnosticCheckItem(
        id = "vpn_interface",
        title = "OS VPN Tunnel Interface",
        value = if (hasVpnTransport) "External VPN Active" else "Disconnected",
        detail = "TJ🪾VPN WireGuard engine connects in Milestone 5.",
        isHealthy = true,
      ),
      DiagnosticCheckItem(
        id = "keystore",
        title = "Android Keystore",
        value = if (capabilities.keystoreAvailable) "Verified Available" else "Unavailable",
        detail = "Required for device-only WireGuard private key protection.",
        isHealthy = capabilities.keystoreAvailable,
      ),
      DiagnosticCheckItem(
        id = "vpn_permission",
        title = "VpnService Authorization",
        value = if (capabilities.vpnPermissionRequired) "Prompt Required on Connect" else "Pre-Authorized",
        detail = "Checked directly via android.net.VpnService.prepare().",
        isHealthy = true,
      ),
      DiagnosticCheckItem(
        id = "android_compat",
        title = "Android OS Compatibility",
        value = "API ${capabilities.androidApiLevel} (Android ${Build.VERSION.RELEASE})",
        detail =
          if (capabilities.androidApiLevel >= Build.VERSION_CODES.Q)
            "Full Android 10+ VpnService & Always-on compatibility."
          else "Legacy Android compatibility mode (API ${capabilities.androidApiLevel}).",
        isHealthy = capabilities.androidApiLevel >= Build.VERSION_CODES.N,
      ),
    )
  }
}
