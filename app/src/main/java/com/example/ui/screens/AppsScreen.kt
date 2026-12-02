package com.example.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BloatRisk
import com.example.data.BloatwareEntry
import com.example.data.ManagedAppInfo
import com.example.shizuku.ShizukuStatus
import com.example.ui.AppFilter
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.FlatSectionCard
import com.example.ui.components.LazyAppIcon
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn

@Composable
fun AppsScreen(
    shizukuStatus: ShizukuStatus,
    apps: List<ManagedAppInfo>,
    bloatware: List<BloatwareEntry>,
    searchQuery: String,
    selectedFilter: AppFilter,
    isLoading: Boolean,
    busyPackage: String?,
    onLoadApps: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onToggleFreeze: (ManagedAppInfo) -> Unit,
    onToggleDisable: (ManagedAppInfo) -> Unit,
    onForceStop: (ManagedAppInfo) -> Unit,
    onClearCache: (ManagedAppInfo) -> Unit,
    onBackupApk: (ManagedAppInfo) -> Unit,
    onUninstallBloatware: (BloatwareEntry) -> Unit,
    onRestoreBloatware: (BloatwareEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (apps.isEmpty()) onLoadApps(false)
    }

    var subTab by remember { mutableIntStateOf(0) }
    val shizukuReady = shizukuStatus == ShizukuStatus.CONNECTED

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("apps_screen")
    ) {
        TabRow(selectedTabIndex = subTab) {
            Tab(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                text = { Text("App Manager") },
                modifier = Modifier.testTag("tab_app_manager")
            )
            Tab(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                text = { Text("De-bloatware") },
                modifier = Modifier.testTag("tab_debloat")
            )
        }

        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (subTab == 0) {
            AppManagerTab(
                shizukuReady = shizukuReady,
                apps = apps,
                searchQuery = searchQuery,
                selectedFilter = selectedFilter,
                busyPackage = busyPackage,
                onRefresh = { onLoadApps(true) },
                onSearchChange = onSearchChange,
                onFilterChange = onFilterChange,
                onToggleFreeze = onToggleFreeze,
                onToggleDisable = onToggleDisable,
                onForceStop = onForceStop,
                onClearCache = onClearCache,
                onBackupApk = onBackupApk
            )
        } else {
            DebloatTab(
                shizukuReady = shizukuReady,
                entries = bloatware,
                busyPackage = busyPackage,
                onUninstall = onUninstallBloatware,
                onRestore = onRestoreBloatware
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppManagerTab(
    shizukuReady: Boolean,
    apps: List<ManagedAppInfo>,
    searchQuery: String,
    selectedFilter: AppFilter,
    busyPackage: String?,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (AppFilter) -> Unit,
    onToggleFreeze: (ManagedAppInfo) -> Unit,
    onToggleDisable: (ManagedAppInfo) -> Unit,
    onForceStop: (ManagedAppInfo) -> Unit,
    onClearCache: (ManagedAppInfo) -> Unit,
    onBackupApk: (ManagedAppInfo) -> Unit
) {
    val context = LocalContext.current
    var pendingDisableApp by remember { mutableStateOf<ManagedAppInfo?>(null) }

    pendingDisableApp?.let { target ->
        val actionWord = if (target.isDisabled) "Enable" else "Disable"
        ConfirmActionDialog(
            title = "$actionWord ${target.label}?",
            message = if (target.isDisabled) {
                "Re-enable ${target.packageName} for user 0?"
            } else {
                "Runs `pm disable-user --user 0 ${target.packageName}`. You can re-enable it anytime from here."
            },
            confirmLabel = actionWord,
            isDestructive = !target.isDisabled,
            onConfirm = {
                pendingDisableApp = null
                onToggleDisable(target)
            },
            onDismiss = { pendingDisableApp = null }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search apps or packages…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("apps_search_input")
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_apps_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh app list")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { onFilterChange(filter) },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                    )
                }
            }
            if (!shizukuReady) {
                Text(
                    text = "Read-only mode: connect Shizuku to freeze, disable, clear cache, or backup APKs.",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarn
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(apps, key = { it.packageName }) { app ->
                val isBusy = busyPackage == app.packageName
                FlatSectionCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyAppIcon(
                            packageName = app.packageName,
                            contentDescription = app.label
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sizeText = Formatter.formatShortFileSize(context, app.sizeBytes)
                            val stateTag = buildString {
                                append(if (app.isSystem) "System" else "User")
                                append(" · $sizeText")
                                if (app.isFrozen) append(" · FROZEN")
                                if (app.isDisabled) append(" · DISABLED")
                            }
                            Text(
                                text = stateTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (app.isFrozen || app.isDisabled) StatusWarn else MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AssistChip(
                            onClick = { onToggleFreeze(app) },
                            enabled = shizukuReady && !isBusy,
                            label = { Text(if (app.isFrozen) "Unfreeze" else "Freeze") },
                            leadingIcon = {
                                Icon(Icons.Filled.AcUnit, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        AssistChip(
                            onClick = { pendingDisableApp = app },
                            enabled = shizukuReady && !isBusy,
                            label = { Text(if (app.isDisabled) "Enable" else "Disable") }
                        )
                        AssistChip(
                            onClick = { onForceStop(app) },
                            enabled = shizukuReady && !isBusy,
                            label = { Text("Force Stop") },
                            leadingIcon = {
                                Icon(Icons.Filled.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        AssistChip(
                            onClick = { onClearCache(app) },
                            enabled = shizukuReady && !isBusy,
                            label = { Text("Clear Cache") },
                            leadingIcon = {
                                Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        AssistChip(
                            onClick = { onBackupApk(app) },
                            enabled = shizukuReady && !isBusy,
                            label = { Text("Backup APK") },
                            leadingIcon = {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DebloatTab(
    shizukuReady: Boolean,
    entries: List<BloatwareEntry>,
    busyPackage: String?,
    onUninstall: (BloatwareEntry) -> Unit,
    onRestore: (BloatwareEntry) -> Unit
) {
    var stepOneTarget by remember { mutableStateOf<BloatwareEntry?>(null) }
    var stepTwoRiskyTarget by remember { mutableStateOf<BloatwareEntry?>(null) }

    stepOneTarget?.let { target ->
        ConfirmActionDialog(
            title = "Uninstall ${target.label}?",
            message = "Auto-backups APK to /sdcard/Download/SystemControl/Backup/${target.packageName}.apk, then runs `pm uninstall --user 0 ${target.packageName}`.",
            confirmLabel = if (target.risk == BloatRisk.CAUTION) "Continue (Step 1/2)" else "Uninstall",
            isDestructive = true,
            onConfirm = {
                stepOneTarget = null
                if (target.risk == BloatRisk.CAUTION) {
                    stepTwoRiskyTarget = target
                } else {
                    onUninstall(target)
                }
            },
            onDismiss = { stepOneTarget = null }
        )
    }

    stepTwoRiskyTarget?.let { risky ->
        ConfirmActionDialog(
            title = "Confirm Risky Package (Step 2/2)",
            message = "${risky.packageName} is marked CAUTION (${risky.description}). Confirm uninstall for user 0?",
            confirmLabel = "Confirm Uninstall",
            isDestructive = true,
            onConfirm = {
                stepTwoRiskyTarget = null
                onUninstall(risky)
            },
            onDismiss = { stepTwoRiskyTarget = null }
        )
    }

    val grouped = remember(entries) { entries.groupBy { it.vendor } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        grouped.forEach { (vendor, vendorEntries) ->
            item(key = "header_$vendor") {
                Text(
                    text = vendor,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(vendorEntries, key = { it.packageName }) { entry ->
                val isBusy = busyPackage == entry.packageName
                FlatSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = entry.label,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = entry.risk.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (entry.risk == BloatRisk.CAUTION) StatusError else StatusOk
                                )
                            }
                            Text(
                                text = entry.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = entry.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (entry.isInstalled) {
                            AssistChip(
                                onClick = { stepOneTarget = entry },
                                enabled = shizukuReady && !isBusy,
                                label = { Text("Uninstall (User 0)") },
                                leadingIcon = {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        } else {
                            AssistChip(
                                onClick = { onRestore(entry) },
                                enabled = shizukuReady && !isBusy,
                                label = { Text("Restore") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
