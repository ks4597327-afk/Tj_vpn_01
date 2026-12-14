package com.example.domain.model

enum class WorldContinent(val displayName: String) {
  ALL("All"),
  NORTH_AMERICA("North America"),
  SOUTH_AMERICA("South America"),
  EUROPE("Europe"),
  AFRICA("Africa"),
  ASIA("Asia"),
  OCEANIA("Oceania"),
}

enum class ServerCategory(val displayName: String) {
  ALL("All"),
  FREE("Free"),
  PREMIUM("Premium"),
  STANDARD("Standard"),
  SECURE_CORE("Multi-Hop"),
}

enum class FeatureAvailabilityStatus(val label: String) {
  AVAILABLE("Available"),
  WAITING_IMPLEMENTATION("Waiting for Implementation"),
  NOT_SUPPORTED("Not Supported on Device"),
}

data class SecurityFeatureItem(
  val id: String,
  val title: String,
  val description: String,
  val status: FeatureAvailabilityStatus,
  val targetMilestone: String,
  val enabled: Boolean = false,
  val osSettingActionAvailable: Boolean = false,
)

data class DiagnosticCheckItem(
  val id: String,
  val title: String,
  val value: String,
  val detail: String,
  val isHealthy: Boolean,
)

data class SubscriptionPlanSpec(
  val tier: AccountTier,
  val title: String,
  val subtitle: String,
  val priceLabel: String,
  val maxDevices: String,
  val highlights: List<String>,
  val billingActive: Boolean = false,
)

data class DeviceRecord(
  val deviceId: String,
  val deviceName: String,
  val osVersion: String,
  val publicKeyFingerprint: String?,
  val isCurrentDevice: Boolean,
)

data class HelpFaqItem(
  val id: String,
  val question: String,
  val answer: String,
)
