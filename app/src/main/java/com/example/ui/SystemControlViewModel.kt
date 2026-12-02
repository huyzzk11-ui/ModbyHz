package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SystemControlApp
import com.example.data.AppPermissionAudit
import com.example.data.AutoRule
import com.example.data.BloatwareEntry
import com.example.data.BoostLogLine
import com.example.data.DnsBlockedEvent
import com.example.data.GameAppInfo
import com.example.data.GameBaseline
import com.example.data.GameDnsRule
import com.example.data.ManagedAppInfo
import com.example.data.PendingRollbackMod
import com.example.data.RuleAction
import com.example.data.RuleTrigger
import com.example.data.SystemMetrics
import com.example.service.AutoRuleService
import com.example.shizuku.CommandLogEntry
import com.example.shizuku.ShellExecutor
import com.example.shizuku.ShellResult
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuStatus
import com.example.vpn.DnsBlockerVpnService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class AppFilter(val label: String) {
    ALL("All"),
    USER("User"),
    SYSTEM("System"),
    FROZEN("Frozen")
}

sealed class UiFeedback {
    data class ToastMessage(val message: String) : UiFeedback()
    data class SnackbarLog(val message: String) : UiFeedback()
}

class SystemControlViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SystemControlApp
    private val systemRepo = app.systemRepository
    private val appRepo = app.appRepository
    private val dataStore = app.settingsDataStore

    val shizukuStatus: StateFlow<ShizukuStatus> = ShizukuManager.status
    val shizukuDisconnectedAlert: StateFlow<Boolean> = ShizukuManager.disconnectedAlert
    val commandLogs: StateFlow<List<CommandLogEntry>> = ShizukuManager.logBuffer.logs

    private val _feedback = MutableSharedFlow<UiFeedback>(extraBufferCapacity = 16)
    val feedback: SharedFlow<UiFeedback> = _feedback.asSharedFlow()

    // Dashboard state
    private val _metrics = MutableStateFlow(SystemMetrics())
    val metrics: StateFlow<SystemMetrics> = _metrics.asStateFlow()

    private val _isRefreshingMetrics = MutableStateFlow(false)
    val isRefreshingMetrics: StateFlow<Boolean> = _isRefreshingMetrics.asStateFlow()

    private val _isBoosting = MutableStateFlow(false)
    val isBoosting: StateFlow<Boolean> = _isBoosting.asStateFlow()

    private val _boostLogs = MutableStateFlow<List<BoostLogLine>>(emptyList())
    val boostLogs: StateFlow<List<BoostLogLine>> = _boostLogs.asStateFlow()

    // App Manager & De-bloatware state
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _appFilter = MutableStateFlow(AppFilter.ALL)
    val appFilter: StateFlow<AppFilter> = _appFilter.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _busyPackage = MutableStateFlow<String?>(null)
    val busyPackage: StateFlow<String?> = _busyPackage.asStateFlow()

    val filteredApps: StateFlow<List<ManagedAppInfo>> = combine(
        appRepo.cachedApps,
        _searchQuery,
        _appFilter
    ) { list, query, filter ->
        val q = query.trim().lowercase()
        list.filter { item ->
            val matchesFilter = when (filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !item.isSystem
                AppFilter.SYSTEM -> item.isSystem
                AppFilter.FROZEN -> item.isFrozen
            }
            val matchesQuery = q.isEmpty() ||
                item.label.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _bloatwareList = MutableStateFlow<List<BloatwareEntry>>(emptyList())
    val bloatwareList: StateFlow<List<BloatwareEntry>> = _bloatwareList.asStateFlow()

    // Permission Auditor state
    private val _permissionAudits = MutableStateFlow<List<AppPermissionAudit>>(emptyList())
    val permissionAudits: StateFlow<List<AppPermissionAudit>> = _permissionAudits.asStateFlow()

    private val _isLoadingPermissions = MutableStateFlow(false)
    val isLoadingPermissions: StateFlow<Boolean> = _isLoadingPermissions.asStateFlow()

    // Game Booster & DNS Asset Blocker state
    private val _games = MutableStateFlow<List<GameAppInfo>>(emptyList())
    val games: StateFlow<List<GameAppInfo>> = _games.asStateFlow()

    val gameBaseline: StateFlow<GameBaseline?> = dataStore.gameBaseline
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val gameWhitelist: StateFlow<Set<String>> = dataStore.gameWhitelist
        .stateIn(viewModelScope, SharingStarted.Lazily, emptySet())

    private val _isGameActionBusy = MutableStateFlow(false)
    val isGameActionBusy: StateFlow<Boolean> = _isGameActionBusy.asStateFlow()

    val dnsRules: StateFlow<List<GameDnsRule>> = dataStore.dnsRules
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val vpnRunning: StateFlow<Boolean> = DnsBlockerVpnService.isRunning
    val vpnBlockedCount: StateFlow<Int> = DnsBlockerVpnService.blockedCount
    val vpnBlockedEvents: StateFlow<List<DnsBlockedEvent>> = DnsBlockerVpnService.blockedEvents

    // System Mods & Auto-Rules state
    private val _isModBusy = MutableStateFlow(false)
    val isModBusy: StateFlow<Boolean> = _isModBusy.asStateFlow()

    private val _pendingRollback = MutableStateFlow<PendingRollbackMod?>(null)
    val pendingRollback: StateFlow<PendingRollbackMod?> = _pendingRollback.asStateFlow()
    private var rollbackJob: Job? = null

    val autoRules: StateFlow<List<AutoRule>> = dataStore.autoRules
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val autoRuleServiceRunning: StateFlow<Boolean> = AutoRuleService.isRunning

    init {
        refreshDashboardMetrics()
    }

    fun requestShizukuPermission() {
        ShizukuManager.requestPermission()
    }

    fun reconnectShizuku() {
        viewModelScope.launch {
            val ok = ShizukuManager.reconnect()
            emitToast(if (ok) "Shizuku reconnected" else "Shizuku still unavailable")
        }
    }

    fun dismissShizukuDisconnectedAlert() {
        ShizukuManager.dismissDisconnectedAlert()
    }

    fun refreshDashboardMetrics() {
        viewModelScope.launch {
            _isRefreshingMetrics.value = true
            _metrics.value = systemRepo.readMetrics()
            _isRefreshingMetrics.value = false
        }
    }

    fun runBoost() {
        if (_isBoosting.value) return
        viewModelScope.launch {
            _isBoosting.value = true
            _boostLogs.value = emptyList()
            systemRepo.runBoost().collect { line ->
                _boostLogs.value = _boostLogs.value + line
            }
            _isBoosting.value = false
            refreshDashboardMetrics()
            emitSnackbar("Boost finished:\n" + _boostLogs.value.joinToString("\n") { "${it.command}: ${it.output}" })
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateAppFilter(filter: AppFilter) {
        _appFilter.value = filter
    }

    fun loadApps(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _isLoadingApps.value = true
            appRepo.loadApps(forceRefresh)
            _bloatwareList.value = appRepo.getBloatwareEntries()
            _isLoadingApps.value = false
        }
    }

    fun toggleFreeze(appInfo: ManagedAppInfo) {
        runAppAction(appInfo.packageName) {
            val freeze = !appInfo.isFrozen
            val res = appRepo.setFrozen(appInfo.packageName, freeze)
            notifyShellResult(
                res,
                if (freeze) "Frozen ${appInfo.label}" else "Unfrozen ${appInfo.label}"
            )
        }
    }

    fun toggleDisable(appInfo: ManagedAppInfo) {
        runAppAction(appInfo.packageName) {
            val disable = !appInfo.isDisabled
            val res = appRepo.setDisabled(appInfo.packageName, disable)
            notifyShellResult(
                res,
                if (disable) "Disabled ${appInfo.label}" else "Enabled ${appInfo.label}"
            )
        }
    }

    fun forceStopApp(appInfo: ManagedAppInfo) {
        runAppAction(appInfo.packageName) {
            val res = appRepo.forceStop(appInfo.packageName)
            notifyShellResult(res, "Force-stopped ${appInfo.label}")
        }
    }

    fun clearAppCache(appInfo: ManagedAppInfo) {
        runAppAction(appInfo.packageName) {
            val res = appRepo.clearCache(appInfo.packageName)
            notifyShellResult(res, "Cleared cache for ${appInfo.label}")
        }
    }

    fun backupAppApk(appInfo: ManagedAppInfo) {
        runAppAction(appInfo.packageName) {
            val res = appRepo.backupApk(appInfo.packageName)
            notifyShellResult(
                res,
                "Saved /sdcard/Download/SystemControl/Backup/${appInfo.packageName}.apk"
            )
        }
    }

    fun uninstallBloatware(entry: BloatwareEntry) {
        runAppAction(entry.packageName) {
            val (backupRes, uninstallRes) = appRepo.uninstallForUser0(entry.packageName)
            _bloatwareList.value = appRepo.getBloatwareEntries()
            val backupMsg = if (backupRes.isSuccess) "APK backed up" else "Backup skipped (${backupRes.combinedOutput()})"
            if (uninstallRes.isSuccess) {
                emitSnackbar("Uninstalled ${entry.label} for user 0\n$backupMsg")
            } else {
                emitToast("Uninstall failed: ${uninstallRes.combinedOutput()}")
            }
        }
    }

    fun restoreBloatware(entry: BloatwareEntry) {
        runAppAction(entry.packageName) {
            val res = appRepo.restoreSystemApp(entry.packageName)
            _bloatwareList.value = appRepo.getBloatwareEntries()
            notifyShellResult(res, "Restored ${entry.label}")
        }
    }

    fun loadPermissions() {
        viewModelScope.launch {
            _isLoadingPermissions.value = true
            _permissionAudits.value = appRepo.auditPermissions()
            _isLoadingPermissions.value = false
        }
    }

    fun revokePermission(pkg: String, permission: String) {
        runAppAction(pkg) {
            val res = appRepo.revokePermission(pkg, permission)
            if (res.isSuccess) {
                emitToast("Revoked ${permission.substringAfterLast('.')}")
                _permissionAudits.value = appRepo.auditPermissions()
            } else {
                emitToast("Revoke failed: ${res.combinedOutput()}")
            }
        }
    }

    fun loadGames() {
        viewModelScope.launch {
            _games.value = appRepo.listGames()
        }
    }

    fun toggleGameWhitelist(packageName: String) {
        viewModelScope.launch {
            val current = gameWhitelist.value.toMutableSet()
            if (!current.add(packageName)) current.remove(packageName)
            dataStore.saveGameWhitelist(current)
        }
    }

    fun enableGameMode(game: GameAppInfo) {
        viewModelScope.launch {
            _isGameActionBusy.value = true
            val results = appRepo.enableGameMode(game.packageName)
            _isGameActionBusy.value = false
            val summary = results.joinToString("\n") { it.combinedOutput() }
            emitSnackbar("Game Mode active for ${game.label}\n$summary")
        }
    }

    fun exitGameMode() {
        viewModelScope.launch {
            _isGameActionBusy.value = true
            val results = appRepo.exitGameMode()
            _isGameActionBusy.value = false
            val summary = results.joinToString("\n") { it.combinedOutput() }
            emitSnackbar("Restored pre-game settings\n$summary")
        }
    }

    fun addDomainToGameRule(
        game: GameAppInfo,
        domain: String,
        isWhitelist: Boolean
    ) {
        val clean = domain.trim().lowercase()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val list = dnsRules.value.toMutableList()
            val idx = list.indexOfFirst { it.gamePackage == game.packageName }
            val existing = if (idx >= 0) list[idx] else GameDnsRule(game.packageName, game.label)
            val updated = if (isWhitelist) {
                existing.copy(whitelist = (existing.whitelist + clean).distinct())
            } else {
                existing.copy(blacklist = (existing.blacklist + clean).distinct())
            }
            if (idx >= 0) list[idx] = updated else list.add(updated)
            dataStore.saveDnsRules(list)
            emitToast("Added $clean")
        }
    }

    fun removeDomainFromGameRule(
        gamePackage: String,
        domain: String,
        isWhitelist: Boolean
    ) {
        viewModelScope.launch {
            val list = dnsRules.value.mapNotNull { rule ->
                if (rule.gamePackage != gamePackage) {
                    rule
                } else {
                    val updated = if (isWhitelist) {
                        rule.copy(whitelist = rule.whitelist - domain)
                    } else {
                        rule.copy(blacklist = rule.blacklist - domain)
                    }
                    if (updated.blacklist.isEmpty() && updated.whitelist.isEmpty()) null else updated
                }
            }
            dataStore.saveDnsRules(list)
        }
    }

    fun startDnsVpn() {
        val intent = Intent(app, DnsBlockerVpnService::class.java).setAction(DnsBlockerVpnService.ACTION_START)
        ContextCompat.startForegroundService(app, intent)
        viewModelScope.launch { dataStore.setDnsBlockerEnabled(true) }
    }

    fun stopDnsVpn() {
        val intent = Intent(app, DnsBlockerVpnService::class.java).setAction(DnsBlockerVpnService.ACTION_STOP)
        app.startService(intent)
        viewModelScope.launch { dataStore.setDnsBlockerEnabled(false) }
    }

    fun applyDpiMod(dpiValue: Int) {
        applyModWithRollback(
            label = "DPI set to $dpiValue",
            applyCmd = "wm density $dpiValue",
            rollbackCmd = "wm density reset"
        )
    }

    fun resetDpiMod() {
        viewModelScope.launch {
            _isModBusy.value = true
            val res = ShellExecutor.run("wm density reset")
            _isModBusy.value = false
            rollbackJob?.cancel()
            _pendingRollback.value = null
            notifyShellResult(res, "DPI reset to default")
        }
    }

    fun applyResolutionMod(width: Int, height: Int) {
        applyModWithRollback(
            label = "Resolution set to ${width}x${height}",
            applyCmd = "wm size ${width}x${height}",
            rollbackCmd = "wm size reset"
        )
    }

    fun resetResolutionMod() {
        viewModelScope.launch {
            _isModBusy.value = true
            val res = ShellExecutor.run("wm size reset")
            _isModBusy.value = false
            rollbackJob?.cancel()
            _pendingRollback.value = null
            notifyShellResult(res, "Resolution reset to default")
        }
    }

    fun applyAnimationScale(scale: String) {
        applyModWithRollback(
            label = "Animation scale set to ${scale}x",
            applyCmd = "settings put global window_animation_scale $scale && settings put global transition_animation_scale $scale && settings put global animator_duration_scale $scale",
            rollbackCmd = "settings put global window_animation_scale 1.0 && settings put global transition_animation_scale 1.0 && settings put global animator_duration_scale 1.0"
        )
    }

    fun takeSilentScreenshot() {
        viewModelScope.launch {
            _isModBusy.value = true
            val res = appRepo.takeSilentScreenshot()
            _isModBusy.value = false
            notifyShellResult(res, "Saved /sdcard/Download/SystemControl/screenshot.png")
        }
    }

    fun keepPendingMod() {
        rollbackJob?.cancel()
        rollbackJob = null
        _pendingRollback.value = null
        emitToast("Changes kept")
    }

    fun rollbackPendingModNow() {
        val pending = _pendingRollback.value ?: return
        rollbackJob?.cancel()
        rollbackJob = null
        _pendingRollback.value = null
        viewModelScope.launch {
            val res = ShellExecutor.run(pending.rollbackCommand)
            notifyShellResult(res, "Rolled back ${pending.label}")
        }
    }

    private fun applyModWithRollback(
        label: String,
        applyCmd: String,
        rollbackCmd: String
    ) {
        viewModelScope.launch {
            _isModBusy.value = true
            val res = ShellExecutor.run(applyCmd)
            _isModBusy.value = false
            if (!res.isSuccess) {
                emitToast("Failed: ${res.combinedOutput()}")
                return@launch
            }

            rollbackJob?.cancel()
            rollbackJob = viewModelScope.launch {
                for (sec in 15 downTo 1) {
                    _pendingRollback.value = PendingRollbackMod(label, rollbackCmd, sec)
                    delay(1000L)
                }
                _pendingRollback.value = null
                ShellExecutor.run(rollbackCmd)
                emitToast("Auto-rolled back: $label")
            }
        }
    }

    fun toggleAutoRuleService(enable: Boolean) {
        viewModelScope.launch {
            dataStore.setAutoRuleServiceEnabled(enable)
            if (enable) {
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, AutoRuleService::class.java)
                )
                emitToast("Auto-Rule monitor started")
            } else {
                app.startService(
                    Intent(app, AutoRuleService::class.java).setAction(AutoRuleService.ACTION_STOP)
                )
                emitToast("Auto-Rule monitor stopped")
            }
        }
    }

    fun addAutoRule(name: String, trigger: RuleTrigger, action: RuleAction) {
        viewModelScope.launch {
            val newRule = AutoRule(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "Rule ${autoRules.value.size + 1}" },
                enabled = true,
                trigger = trigger,
                action = action
            )
            dataStore.saveAutoRules(autoRules.value + newRule)
            emitToast("Rule added")
        }
    }

    fun toggleAutoRuleEnabled(ruleId: String) {
        viewModelScope.launch {
            val updated = autoRules.value.map {
                if (it.id == ruleId) it.copy(enabled = !it.enabled) else it
            }
            dataStore.saveAutoRules(updated)
        }
    }

    fun deleteAutoRule(ruleId: String) {
        viewModelScope.launch {
            dataStore.saveAutoRules(autoRules.value.filterNot { it.id == ruleId })
            emitToast("Rule removed")
        }
    }

    fun clearLogs() {
        ShizukuManager.logBuffer.clear()
        emitToast("Logs cleared")
    }

    private fun runAppAction(packageName: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _busyPackage.value = packageName
            try {
                block()
            } finally {
                _busyPackage.value = null
            }
        }
    }

    private fun notifyShellResult(result: ShellResult, successMsg: String) {
        if (result.isSuccess) {
            emitToast(successMsg)
        } else {
            emitToast("Error (${result.code}): ${result.combinedOutput()}")
        }
    }

    private fun emitToast(message: String) {
        _feedback.tryEmit(UiFeedback.ToastMessage(message))
    }

    private fun emitSnackbar(message: String) {
        _feedback.tryEmit(UiFeedback.SnackbarLog(message))
    }
}
