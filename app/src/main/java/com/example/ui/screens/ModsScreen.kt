package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.AutoRule
import com.example.data.PendingRollbackMod
import com.example.data.RuleAction
import com.example.data.RuleTrigger
import com.example.shizuku.ShizukuStatus
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.FlatSectionCard
import com.example.ui.theme.StatusWarn

@Composable
fun ModsScreen(
    shizukuStatus: ShizukuStatus,
    isModBusy: Boolean,
    pendingRollback: PendingRollbackMod?,
    autoRules: List<AutoRule>,
    autoRuleServiceRunning: Boolean,
    onApplyDpi: (Int) -> Unit,
    onResetDpi: () -> Unit,
    onApplyResolution: (Int, Int) -> Unit,
    onResetResolution: () -> Unit,
    onApplyAnimScale: (String) -> Unit,
    onTakeScreenshot: () -> Unit,
    onKeepRollback: () -> Unit,
    onRollbackNow: () -> Unit,
    onToggleAutoRuleService: (Boolean) -> Unit,
    onAddAutoRule: (String, RuleTrigger, RuleAction) -> Unit,
    onToggleAutoRuleEnabled: (String) -> Unit,
    onDeleteAutoRule: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var subTab by remember { mutableIntStateOf(0) }
    val shizukuReady = shizukuStatus == ShizukuStatus.CONNECTED

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("mods_screen")
    ) {
        TabRow(selectedTabIndex = subTab) {
            Tab(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                text = { Text("System Mods") },
                modifier = Modifier.testTag("tab_system_mods")
            )
            Tab(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                text = { Text("Auto-Rules") },
                modifier = Modifier.testTag("tab_auto_rules")
            )
        }

        if (isModBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (subTab == 0) {
            SystemModsTab(
                shizukuReady = shizukuReady,
                pendingRollback = pendingRollback,
                onApplyDpi = onApplyDpi,
                onResetDpi = onResetDpi,
                onApplyResolution = onApplyResolution,
                onResetResolution = onResetResolution,
                onApplyAnimScale = onApplyAnimScale,
                onTakeScreenshot = onTakeScreenshot,
                onKeepRollback = onKeepRollback,
                onRollbackNow = onRollbackNow
            )
        } else {
            AutoRulesTab(
                shizukuReady = shizukuReady,
                rules = autoRules,
                serviceRunning = autoRuleServiceRunning,
                onToggleService = onToggleAutoRuleService,
                onAddRule = onAddAutoRule,
                onToggleRule = onToggleAutoRuleEnabled,
                onDeleteRule = onDeleteAutoRule
            )
        }
    }
}

@Composable
private fun SystemModsTab(
    shizukuReady: Boolean,
    pendingRollback: PendingRollbackMod?,
    onApplyDpi: (Int) -> Unit,
    onResetDpi: () -> Unit,
    onApplyResolution: (Int, Int) -> Unit,
    onResetResolution: () -> Unit,
    onApplyAnimScale: (String) -> Unit,
    onTakeScreenshot: () -> Unit,
    onKeepRollback: () -> Unit,
    onRollbackNow: () -> Unit
) {
    var dpiInput by remember { mutableStateOf("420") }
    var widthInput by remember { mutableStateOf("1080") }
    var heightInput by remember { mutableStateOf("2400") }

    var pendingConfirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    pendingConfirm?.let { (desc, action) ->
        ConfirmActionDialog(
            title = "Confirm System Mod",
            message = "$desc\n\nAuto-rollback will revert this change after 15 seconds unless you tap Keep.",
            confirmLabel = "Apply",
            isDestructive = true,
            onConfirm = {
                pendingConfirm = null
                action()
            },
            onDismiss = { pendingConfirm = null }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (pendingRollback != null) {
            item {
                FlatSectionCard {
                    Text(
                        text = "${pendingRollback.label} — Reverting in ${pendingRollback.secondsRemaining}s",
                        style = MaterialTheme.typography.titleMedium,
                        color = StatusWarn
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onKeepRollback,
                            modifier = Modifier.testTag("keep_mod_button")
                        ) {
                            Text("Keep")
                        }
                        OutlinedButton(
                            onClick = onRollbackNow,
                            modifier = Modifier.testTag("rollback_now_button")
                        ) {
                            Text("Rollback Now")
                        }
                    }
                }
            }
        }

        if (!shizukuReady) {
            item {
                Text(
                    text = "Shizuku unavailable: System Mods are disabled in read-only mode.",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarn
                )
            }
        }

        item {
            FlatSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.DisplaySettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Display Density (DPI)", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = dpiInput,
                    onValueChange = { dpiInput = it.filter { c -> c.isDigit() } },
                    label = { Text("DPI (e.g. 360 - 540)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val dpi = dpiInput.toIntOrNull()?.coerceIn(120, 960) ?: return@Button
                            pendingConfirm = "Run `wm density $dpi`?" to { onApplyDpi(dpi) }
                        },
                        enabled = shizukuReady
                    ) { Text("Apply DPI") }
                    OutlinedButton(
                        onClick = onResetDpi,
                        enabled = shizukuReady
                    ) { Text("Reset") }
                }
            }
        }

        item {
            FlatSectionCard {
                Text("Screen Resolution (WxH)", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthInput,
                        onValueChange = { widthInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Width") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightInput,
                        onValueChange = { heightInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Height") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val w = widthInput.toIntOrNull()?.coerceIn(320, 4096) ?: return@Button
                            val h = heightInput.toIntOrNull()?.coerceIn(480, 4096) ?: return@Button
                            pendingConfirm = "Run `wm size ${w}x$h`?" to { onApplyResolution(w, h) }
                        },
                        enabled = shizukuReady
                    ) { Text("Apply Size") }
                    OutlinedButton(
                        onClick = onResetResolution,
                        enabled = shizukuReady
                    ) { Text("Reset") }
                }
            }
        }

        item {
            FlatSectionCard {
                Text("Animation Scale", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Sets window, transition, and animator duration scale",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("0.0", "0.5", "1.0").forEach { scale ->
                        OutlinedButton(
                            onClick = {
                                pendingConfirm = "Set all animation scales to ${scale}x?" to {
                                    onApplyAnimScale(scale)
                                }
                            },
                            enabled = shizukuReady
                        ) {
                            Text("${scale}x")
                        }
                    }
                }
            }
        }

        item {
            FlatSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Silent Screenshot", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "screencap -p /sdcard/Download/SystemControl/screenshot.png",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onTakeScreenshot,
                        enabled = shizukuReady,
                        modifier = Modifier.testTag("silent_screenshot_button")
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Capture")
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoRulesTab(
    shizukuReady: Boolean,
    rules: List<AutoRule>,
    serviceRunning: Boolean,
    onToggleService: (Boolean) -> Unit,
    onAddRule: (String, RuleTrigger, RuleAction) -> Unit,
    onToggleRule: (String) -> Unit,
    onDeleteRule: (String) -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    if (showAddDialog) {
        AddAutoRuleDialog(
            onAdd = { name, trigger, action ->
                showAddDialog = false
                onAddRule(name, trigger, action)
            },
            onDismiss = { showAddDialog = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FlatSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Rule Engine Service",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Uses UsageStats + BroadcastReceiver when enabled",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = serviceRunning,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            onToggleService(enable)
                        },
                        enabled = shizukuReady || serviceRunning,
                        modifier = Modifier.testTag("auto_rule_service_switch")
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(intent) }
                        }
                    ) {
                        Text("Usage Access")
                    }
                    Button(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_auto_rule_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Rule")
                    }
                }
            }
        }

        if (rules.isEmpty()) {
            item {
                FlatSectionCard {
                    Text(
                        text = "No Auto-Rules configured yet. Tap Add Rule to automate actions on app launch, Wi-Fi connect, or low battery.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(rules, key = { it.id }) { rule ->
                FlatSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rule.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "IF ${describeTrigger(rule.trigger)} → THEN ${describeAction(rule.action)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onToggleRule(rule.id) }
                        )
                        IconButton(onClick = { onDeleteRule(rule.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete rule ${rule.name}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddAutoRuleDialog(
    onAdd: (String, RuleTrigger, RuleAction) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var triggerKind by remember { mutableIntStateOf(0) } // 0=AppOpened, 1=Wifi, 2=Battery<20
    var triggerParam by remember { mutableStateOf("com.zhiliaoapp.musically") }
    var actionKind by remember { mutableIntStateOf(0) } // 0=KillApp, 1=EnableDND, 2=ChangeDpi
    var actionParam by remember { mutableStateOf("420") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Auto-Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Rule Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Trigger", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = triggerKind == 0, onClick = { triggerKind = 0 }, label = { Text("App") })
                    FilterChip(selected = triggerKind == 1, onClick = { triggerKind = 1 }, label = { Text("Wi-Fi") })
                    FilterChip(selected = triggerKind == 2, onClick = { triggerKind = 2 }, label = { Text("Bat<20%") })
                }
                if (triggerKind != 2) {
                    OutlinedTextField(
                        value = triggerParam,
                        onValueChange = { triggerParam = it },
                        label = { Text(if (triggerKind == 0) "Package Name" else "Wi-Fi SSID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text("Action", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = actionKind == 0, onClick = { actionKind = 0 }, label = { Text("Kill App") })
                    FilterChip(selected = actionKind == 1, onClick = { actionKind = 1 }, label = { Text("DND") })
                    FilterChip(selected = actionKind == 2, onClick = { actionKind = 2 }, label = { Text("DPI") })
                }
                if (actionKind != 1) {
                    OutlinedTextField(
                        value = actionParam,
                        onValueChange = { actionParam = it },
                        label = { Text(if (actionKind == 0) "Package to Kill" else "Target DPI") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trigger = when (triggerKind) {
                        0 -> RuleTrigger.AppOpened(triggerParam.trim())
                        1 -> RuleTrigger.WifiConnected(triggerParam.trim())
                        else -> RuleTrigger.BatteryBelow(20)
                    }
                    val action = when (actionKind) {
                        0 -> RuleAction.KillApp(actionParam.trim())
                        1 -> RuleAction.EnableDnd
                        else -> RuleAction.ChangeDpi(actionParam.toIntOrNull()?.coerceIn(120, 960) ?: 420)
                    }
                    onAdd(name.trim(), trigger, action)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun describeTrigger(trigger: RuleTrigger): String = when (trigger) {
    is RuleTrigger.AppOpened -> "App opened (${trigger.packageName})"
    is RuleTrigger.WifiConnected -> "Wi-Fi (${trigger.ssid})"
    is RuleTrigger.BatteryBelow -> "Battery < ${trigger.thresholdPercent}%"
}

private fun describeAction(action: RuleAction): String = when (action) {
    is RuleAction.KillApp -> "Kill ${action.packageName}"
    RuleAction.EnableDnd -> "Enable DND"
    is RuleAction.ChangeDpi -> "Set DPI ${action.dpi}"
}
