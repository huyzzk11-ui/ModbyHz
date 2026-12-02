package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import com.example.shizuku.ShellExecutor
import com.example.shizuku.ShellResult
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

class AppRepository(
    private val context: Context,
    private val dataStore: SettingsDataStore
) {
    private val pm: PackageManager = context.packageManager

    private val _cachedApps = MutableStateFlow<List<ManagedAppInfo>>(emptyList())
    val cachedApps: StateFlow<List<ManagedAppInfo>> = _cachedApps.asStateFlow()

    suspend fun loadApps(forceRefresh: Boolean = false): List<ManagedAppInfo> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh && _cachedApps.value.isNotEmpty()) {
                return@withContext _cachedApps.value
            }

            val shizukuConnected = ShizukuManager.status.value == ShizukuStatus.CONNECTED
            val userPkgs = mutableSetOf<String>()
            val systemPkgs = mutableSetOf<String>()
            val disabledPkgs = mutableSetOf<String>()

            if (shizukuConnected) {
                ShellExecutor.run("pm list packages -3").stdout.lineSequence()
                    .mapNotNull { parsePackageLine(it) }
                    .forEach { userPkgs.add(it) }
                ShellExecutor.run("pm list packages -s").stdout.lineSequence()
                    .mapNotNull { parsePackageLine(it) }
                    .forEach { systemPkgs.add(it) }
                ShellExecutor.run("pm list packages -d").stdout.lineSequence()
                    .mapNotNull { parsePackageLine(it) }
                    .forEach { disabledPkgs.add(it) }
            }

            val installed = getInstalledApplicationsCompat()
            val mapped = installed.mapNotNull { appInfo ->
                if (appInfo.packageName == context.packageName) return@mapNotNull null
                val isSystem = if (systemPkgs.isNotEmpty() || userPkgs.isNotEmpty()) {
                    systemPkgs.contains(appInfo.packageName) && !userPkgs.contains(appInfo.packageName)
                } else {
                    (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                }
                val isSuspended = (appInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
                val isDisabled = disabledPkgs.contains(appInfo.packageName) || !appInfo.enabled
                val sizeBytes = try {
                    File(appInfo.sourceDir).length()
                } catch (_: Throwable) {
                    0L
                }
                val label = try {
                    appInfo.loadLabel(pm).toString()
                } catch (_: Throwable) {
                    appInfo.packageName
                }
                ManagedAppInfo(
                    packageName = appInfo.packageName,
                    label = label,
                    isSystem = isSystem,
                    isFrozen = isSuspended,
                    isDisabled = isDisabled,
                    sizeBytes = sizeBytes
                )
            }.sortedBy { it.label.lowercase() }

            _cachedApps.value = mapped
            mapped
        }

    suspend fun setFrozen(packageName: String, freeze: Boolean): ShellResult {
        val quoted = ShellExecutor.quote(packageName)
        val cmd = if (freeze) "pm suspend $quoted" else "pm unsuspend $quoted"
        val res = ShellExecutor.run(cmd)
        if (res.isSuccess) {
            _cachedApps.value = _cachedApps.value.map {
                if (it.packageName == packageName) it.copy(isFrozen = freeze) else it
            }
        }
        return res
    }

    suspend fun setDisabled(packageName: String, disable: Boolean): ShellResult {
        val quoted = ShellExecutor.quote(packageName)
        val cmd = if (disable) "pm disable-user --user 0 $quoted" else "pm enable $quoted"
        val res = ShellExecutor.run(cmd)
        if (res.isSuccess) {
            _cachedApps.value = _cachedApps.value.map {
                if (it.packageName == packageName) it.copy(isDisabled = disable) else it
            }
        }
        return res
    }

    suspend fun forceStop(packageName: String): ShellResult {
        return ShellExecutor.run("am force-stop ${ShellExecutor.quote(packageName)}")
    }

    suspend fun clearCache(packageName: String): ShellResult {
        return ShellExecutor.run("pm clear --cache-only ${ShellExecutor.quote(packageName)}")
    }

    suspend fun backupApk(packageName: String): ShellResult {
        val quoted = ShellExecutor.quote(packageName)
        val pathRes = ShellExecutor.run("pm path $quoted")
        if (!pathRes.isSuccess) return pathRes
        val apkPath = pathRes.stdout.lineSequence()
            .firstOrNull { it.startsWith("package:") }
            ?.removePrefix("package:")
            ?.trim()
            ?: return ShellResult(-1, "", "Could not resolve APK path for $packageName")

        val destDir = "/sdcard/Download/SystemControl/Backup"
        val destFile = "$destDir/$packageName.apk"
        return ShellExecutor.run(
            "mkdir -p ${ShellExecutor.quote(destDir)} && cp ${ShellExecutor.quote(apkPath)} ${ShellExecutor.quote(destFile)}"
        )
    }

    suspend fun getBloatwareEntries(): List<BloatwareEntry> = withContext(Dispatchers.IO) {
        val installedSet = getInstalledApplicationsCompat().map { it.packageName }.toSet()
        BloatwareCatalog.entries.map { entry ->
            entry.copy(isInstalled = installedSet.contains(entry.packageName))
        }
    }

    suspend fun uninstallForUser0(packageName: String): Pair<ShellResult, ShellResult> {
        val backupRes = backupApk(packageName)
        val uninstallRes = ShellExecutor.run(
            "pm uninstall --user 0 ${ShellExecutor.quote(packageName)}"
        )
        if (uninstallRes.isSuccess) {
            _cachedApps.value = _cachedApps.value.filterNot { it.packageName == packageName }
        }
        return backupRes to uninstallRes
    }

    suspend fun restoreSystemApp(packageName: String): ShellResult {
        val res = ShellExecutor.run("pm install-existing ${ShellExecutor.quote(packageName)}")
        if (res.isSuccess) {
            loadApps(forceRefresh = true)
        }
        return res
    }

    suspend fun auditPermissions(): List<AppPermissionAudit> = withContext(Dispatchers.IO) {
        val packages = getInstalledPackagesWithPermissionsCompat()
        packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            if (pkgInfo.packageName == context.packageName) return@mapNotNull null
            val requested = pkgInfo.requestedPermissions ?: return@mapNotNull null
            val flags = pkgInfo.requestedPermissionsFlags

            val dangerousFound = mutableListOf<PermissionItem>()
            requested.forEachIndexed { index, perm ->
                val groupLabel = mapDangerousGroup(perm) ?: return@forEachIndexed
                val granted = flags != null &&
                    index < flags.size &&
                    (flags[index] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                if (!granted) return@forEachIndexed

                val revocable = isRuntimeDangerousPermission(perm)
                dangerousFound.add(
                    PermissionItem(
                        permission = perm,
                        groupLabel = groupLabel,
                        isRuntimeRevocable = revocable
                    )
                )
            }

            if (dangerousFound.isEmpty()) return@mapNotNull null
            val label = try {
                appInfo.loadLabel(pm).toString()
            } catch (_: Throwable) {
                pkgInfo.packageName
            }
            AppPermissionAudit(
                packageName = pkgInfo.packageName,
                label = label,
                isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                dangerousPermissions = dangerousFound.sortedBy { it.groupLabel },
                privacyScore = dangerousFound.size
            )
        }.sortedByDescending { it.privacyScore }
    }

    suspend fun revokePermission(packageName: String, permission: String): ShellResult {
        return ShellExecutor.run(
            "pm revoke ${ShellExecutor.quote(packageName)} ${ShellExecutor.quote(permission)}"
        )
    }

    suspend fun listGames(): List<GameAppInfo> = withContext(Dispatchers.IO) {
        val apps = getInstalledApplicationsCompat()
        apps.mapNotNull { appInfo ->
            val isCategoryGame = appInfo.category == ApplicationInfo.CATEGORY_GAME
            @Suppress("DEPRECATION")
            val isLegacyGame = (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            if (!isCategoryGame && !isLegacyGame) return@mapNotNull null
            val label = try {
                appInfo.loadLabel(pm).toString()
            } catch (_: Throwable) {
                appInfo.packageName
            }
            GameAppInfo(packageName = appInfo.packageName, label = label)
        }.sortedBy { it.label.lowercase() }
    }

    suspend fun enableGameMode(gamePackage: String): List<ShellResult> {
        val results = mutableListOf<ShellResult>()
        val prevZen = ShellExecutor.run("settings get global zen_mode").stdout.trim().ifBlank { "0" }
        val prevRefresh = ShellExecutor.run("settings get system peak_refresh_rate").stdout.trim()
        dataStore.saveGameBaseline(
            GameBaseline(
                activeGamePackage = gamePackage,
                previousZenMode = prevZen,
                previousPeakRefreshRate = prevRefresh
            )
        )

        results += ShellExecutor.run("settings put global zen_mode 1")
        results += ShellExecutor.run("settings put system peak_refresh_rate 60")

        val whitelist = dataStore.gameWhitelist.first() + gamePackage + context.packageName
        if (whitelist.size <= 2) {
            results += ShellExecutor.run("am kill-all")
        } else {
            // Note: Android's `am kill-all` does not support an exclude list without root.
            // When whitelist entries exist, selectively kill non-whitelisted background processes via `am kill`.
            val appsToKill = _cachedApps.value
                .ifEmpty { loadApps() }
                .filter { !it.isSystem && !whitelist.contains(it.packageName) }
                .take(40)
            if (appsToKill.isEmpty()) {
                results += ShellExecutor.run("am kill-all")
            } else {
                val joined = appsToKill.joinToString("; ") {
                    "am kill ${ShellExecutor.quote(it.packageName)}"
                }
                results += ShellExecutor.run(joined)
            }
        }
        return results
    }

    suspend fun exitGameMode(): List<ShellResult> {
        val baseline = dataStore.gameBaseline.first() ?: return emptyList()
        val results = mutableListOf<ShellResult>()
        val zenValue = baseline.previousZenMode.takeIf { it.isNotBlank() && it != "null" } ?: "0"
        results += ShellExecutor.run("settings put global zen_mode ${ShellExecutor.quote(zenValue)}")
        if (baseline.previousPeakRefreshRate.isBlank() || baseline.previousPeakRefreshRate == "null") {
            results += ShellExecutor.run("settings delete system peak_refresh_rate")
        } else {
            results += ShellExecutor.run(
                "settings put system peak_refresh_rate ${ShellExecutor.quote(baseline.previousPeakRefreshRate)}"
            )
        }
        dataStore.saveGameBaseline(null)
        return results
    }

    suspend fun takeSilentScreenshot(): ShellResult {
        val dir = "/sdcard/Download/SystemControl"
        val file = "$dir/screenshot.png"
        return ShellExecutor.run("mkdir -p $dir && screencap -p $file")
    }

    private fun parsePackageLine(line: String): String? {
        val trimmed = line.trim()
        return if (trimmed.startsWith("package:")) {
            trimmed.removePrefix("package:").trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
    }

    private fun getInstalledApplicationsCompat(): List<ApplicationInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
    }

    private fun getInstalledPackagesWithPermissionsCompat(): List<PackageInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }
    }

    private fun isRuntimeDangerousPermission(permission: String): Boolean {
        return try {
            val info = pm.getPermissionInfo(permission, 0)
            info.protection == PermissionInfo.PROTECTION_DANGEROUS
        } catch (_: Throwable) {
            false
        }
    }

    private fun mapDangerousGroup(permission: String): String? = when (permission) {
        Manifest.permission.CAMERA -> "CAMERA"
        Manifest.permission.RECORD_AUDIO -> "MICROPHONE"
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_BACKGROUND_LOCATION -> "LOCATION"
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.GET_ACCOUNTS -> "CONTACTS"
        Manifest.permission.READ_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.RECEIVE_MMS,
        Manifest.permission.RECEIVE_WAP_PUSH -> "SMS"
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.PROCESS_OUTGOING_CALLS -> "CALL_LOG"
        else -> null
    }
}
