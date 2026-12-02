package com.example.data

enum class BloatRisk {
    SAFE,
    CAUTION
}

data class SystemMetrics(
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val cpuLoadPercent: Float? = null,
    val tempCelsius: Float? = null,
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val backgroundAppCount: Int? = null
)

data class BoostLogLine(
    val command: String,
    val output: String,
    val success: Boolean
)

data class ManagedAppInfo(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val isFrozen: Boolean,
    val isDisabled: Boolean,
    val sizeBytes: Long
)

data class BloatwareEntry(
    val packageName: String,
    val label: String,
    val vendor: String,
    val risk: BloatRisk,
    val description: String,
    val isInstalled: Boolean = false
)

data class AppPermissionAudit(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val dangerousPermissions: List<PermissionItem>,
    val privacyScore: Int
)

data class PermissionItem(
    val permission: String,
    val groupLabel: String,
    val isRuntimeRevocable: Boolean
)

data class GameAppInfo(
    val packageName: String,
    val label: String
)

data class GameDnsRule(
    val gamePackage: String,
    val gameLabel: String,
    val blacklist: List<String> = emptyList(),
    val whitelist: List<String> = emptyList()
)

data class DnsBlockedEvent(
    val timestampMs: Long,
    val domain: String,
    val matchedRule: String
)

sealed class RuleTrigger {
    data class AppOpened(val packageName: String) : RuleTrigger()
    data class WifiConnected(val ssid: String) : RuleTrigger()
    data class BatteryBelow(val thresholdPercent: Int) : RuleTrigger()
}

sealed class RuleAction {
    data class KillApp(val packageName: String) : RuleAction()
    data object EnableDnd : RuleAction()
    data class ChangeDpi(val dpi: Int) : RuleAction()
}

data class AutoRule(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val trigger: RuleTrigger,
    val action: RuleAction
)

data class GameBaseline(
    val activeGamePackage: String,
    val previousZenMode: String,
    val previousPeakRefreshRate: String
)

data class PendingRollbackMod(
    val label: String,
    val rollbackCommand: String,
    val secondsRemaining: Int
)
