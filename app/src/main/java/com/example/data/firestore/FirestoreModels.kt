package com.example.data.firestore

import androidx.annotation.Keep
import com.example.domain.model.AccountTier
import com.example.domain.model.ServerHealthStatus
import com.example.domain.model.ServerNode
import com.example.domain.model.VpnProtocol
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class FirestoreUserProfile(
  val uid: String = "",
  val email: String? = null,
  val username: String = "",
  val photoURL: String? = null,
  val accountType: String = "free",
  val emailVerified: Boolean = false,
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
) {
  fun toAccountTier(): AccountTier =
    when (accountType.lowercase()) {
      "guest" -> AccountTier.GUEST
      "premium" -> AccountTier.PREMIUM
      else -> AccountTier.FREE
    }

  fun toCreateMap(): Map<String, Any> =
    mapOf(
        "uid" to uid,
        "email" to email,
        "username" to username,
        "photoURL" to photoURL,
        "accountType" to accountType,
        "emailVerified" to emailVerified,
        "createdAt" to (createdAt ?: FieldValue.serverTimestamp()),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      .filterValues { it != null }
      .mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class FirestoreDevice(
  @DocumentId val id: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val platform: String = "android",
  val active: Boolean = true,
  val registeredAt: Timestamp? = null,
  val lastSeenAt: Timestamp? = null,
) {
  fun toCreateMap(): Map<String, Any> =
    mapOf(
      "deviceId" to deviceId,
      "deviceName" to deviceName,
      "platform" to platform,
      "active" to active,
      "registeredAt" to (registeredAt ?: FieldValue.serverTimestamp()),
      "lastSeenAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreCountry(
  @DocumentId val id: String = "",
  val name: String = "",
  val code: String = "",
  val continent: String = "",
  val flag: String = "",
  val enabled: Boolean = false,
)

@Keep
@IgnoreExtraProperties
data class FirestoreServer(
  @DocumentId val id: String = "",
  val serverId: String = "",
  val countryId: String = "",
  val countryName: String = "",
  val city: String = "",
  val publicEndpoint: String = "",
  val protocol: String = "WIREGUARD",
  val status: String = "OFFLINE",
  val accessTier: String = "FREE",
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
) {
  fun toDomainNode(continent: String): ServerNode {
    val resolvedStatus =
      ServerHealthStatus.entries.firstOrNull { it.name == status.uppercase() }
        ?: ServerHealthStatus.OFFLINE
    val resolvedProtocol =
      VpnProtocol.entries.firstOrNull { it.name == protocol.uppercase() } ?: VpnProtocol.WIREGUARD
    return ServerNode(
      serverId = serverId.ifBlank { id },
      continent = continent.ifBlank { "Global" },
      countryName = countryName,
      countryCode = countryId.uppercase(),
      city = city,
      publicEndpoint = publicEndpoint,
      supportedProtocol = resolvedProtocol,
      available = resolvedStatus == ServerHealthStatus.HEALTHY,
      measuredLatencyMs = null,
      measuredLoadPercent = null,
      requiresPremium = accessTier.uppercase() == "PREMIUM",
      healthStatus = resolvedStatus,
    )
  }
}

@Keep
@IgnoreExtraProperties
data class FirestoreSubscription(
  @DocumentId val id: String = "",
  val plan: String = "FREE",
  val status: String = "ACTIVE",
  val expiryDate: Timestamp? = null,
  val provider: String = "SYSTEM_FREE",
  val updatedAt: Timestamp? = null,
)
