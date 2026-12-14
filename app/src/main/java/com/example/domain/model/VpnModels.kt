package com.example.domain.model

enum class VpnProtocol(val displayName: String) {
  WIREGUARD("WireGuard")
}

enum class AccountTier {
  GUEST,
  FREE,
  PREMIUM,
}

enum class ServerHealthStatus {
  HEALTHY,
  DEGRADED,
  OFFLINE,
  MAINTENANCE,
}

data class ServerNode(
  val serverId: String,
  val continent: String,
  val countryName: String,
  val countryCode: String,
  val city: String,
  val publicEndpoint: String,
  val supportedProtocol: VpnProtocol,
  val available: Boolean,
  val measuredLatencyMs: Int?,
  val measuredLoadPercent: Int?,
  val requiresPremium: Boolean,
  val healthStatus: ServerHealthStatus,
)

sealed interface VpnConnectionState {
  data object Disconnected : VpnConnectionState

  data class Preparing(val server: ServerNode) : VpnConnectionState

  data class Connecting(val server: ServerNode) : VpnConnectionState

  data class Connected(
    val server: ServerNode,
    val interfaceAddress: String,
    val dnsServers: List<String>,
    val bytesRx: Long,
    val bytesTx: Long,
    val connectedSinceEpochMs: Long,
  ) : VpnConnectionState

  data class Disconnecting(val server: ServerNode?) : VpnConnectionState

  data class Error(val message: String, val recoverable: Boolean) : VpnConnectionState
}

data class SecuritySettings(
  val inAppKillSwitchEnabled: Boolean = false,
  val blockIpv6Leaks: Boolean = true,
  val customSecureDns: String = "1.1.1.1",
  val autoReconnect: Boolean = true,
  val splitTunnelExcludedPackages: Set<String> = emptySet(),
)

data class SessionIdentity(
  val uid: String,
  val accountId: String,
  val displayName: String,
  val email: String?,
  val tier: AccountTier,
  val isGuest: Boolean,
  val emailVerified: Boolean,
)

enum class MilestoneStatus {
  COMPLETED,
  IN_PROGRESS,
  PLANNED,
}

data class MilestoneStage(
  val number: Int,
  val title: String,
  val summary: String,
  val status: MilestoneStatus,
)
