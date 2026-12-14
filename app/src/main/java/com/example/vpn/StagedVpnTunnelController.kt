package com.example.vpn

import com.example.domain.model.SecuritySettings
import com.example.domain.model.ServerNode
import com.example.domain.model.VpnConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Milestone 2 staged controller: strictly enforces the rule against simulating a VPN connection.
 * Invoking connect() informs the user honestly that the genuine WireGuard engine arrives in Milestone 5.
 */
class StagedVpnTunnelController : VpnTunnelController {
  private val _connectionState =
    MutableStateFlow<VpnConnectionState>(VpnConnectionState.Disconnected)
  override val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

  override suspend fun connect(server: ServerNode, settings: SecuritySettings): Result<Unit> {
    val msg = "VPN engine not yet connected — coming in Milestone 5"
    _connectionState.value = VpnConnectionState.Error(message = msg, recoverable = true)
    return Result.failure(IllegalStateException(msg))
  }

  suspend fun requestStagedConnect(): String {
    val msg = "VPN engine not yet connected — coming in Milestone 5"
    _connectionState.value = VpnConnectionState.Error(message = msg, recoverable = true)
    return msg
  }

  override suspend fun disconnect(): Result<Unit> {
    _connectionState.value = VpnConnectionState.Disconnected
    return Result.success(Unit)
  }

  fun clearNotice() {
    _connectionState.value = VpnConnectionState.Disconnected
  }
}
