package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.DnsBlockedEvent
import com.example.data.GameAppInfo
import com.example.data.GameBaseline
import com.example.data.GameDnsRule
import com.example.shizuku.ShizukuStatus
import com.example.ui.components.FlatSectionCard
import com.example.ui.components.LazyAppIcon
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn

@Composable
fun GameScreen(
    shizukuStatus: ShizukuStatus,
    games: List<GameAppInfo>,
    gameBaseline: GameBaseline?,
    gameWhitelist: Set<String>,
    isGameBusy: Boolean,
    dnsRules: List<GameDnsRule>,
    vpnRunning: Boolean,
    vpnBlockedCount: Int,
    vpnBlockedEvents: List<DnsBlockedEvent>,
    onLoadGames: () -> Unit,
    onEnableGameMode: (GameAppInfo) -> Unit,
    onExitGameMode: () -> Unit,
    onToggleWhitelist: (String) -> Unit,
    onAddDomainRule: (GameAppInfo, String, Boolean) -> Unit,
    onRemoveDomainRule: (String, String, Boolean) -> Unit,
    onStartVpn: () -> Unit,
    onStopVpn: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        onLoadGames()
    }

    var subTab by remember { mutableIntStateOf(0) }
    val shizukuReady = shizukuStatus == ShizukuStatus.CONNECTED

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("game_screen")
    ) {
        TabRow(selectedTabIndex = subTab) {
            Tab(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                text = { Text("Game Booster") },
                modifier = Modifier.testTag("tab_game_booster")
            )
            Tab(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                text = { Text("Asset Blocker") },
                modifier = Modifier.testTag("tab_asset_blocker")
            )
        }

        if (subTab == 0) {
            GameBoosterTab(
                shizukuReady = shizukuReady,
                games = games,
                baseline = gameBaseline,
                whitelist = gameWhitelist,
                isBusy = isGameBusy,
                onEnableGameMode = onEnableGameMode,
                onExitGameMode = onExitGameMode,
                onToggleWhitelist = onToggleWhitelist
            )
        } else {
            AssetBlockerTab(
                games = games,
                dnsRules = dnsRules,
                vpnRunning = vpnRunning,
                blockedCount = vpnBlockedCount,
                blockedEvents = vpnBlockedEvents,
                onAddDomainRule = onAddDomainRule,
                onRemoveDomainRule = onRemoveDomainRule,
                onStartVpn = onStartVpn,
                onStopVpn = onStopVpn
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameBoosterTab(
    shizukuReady: Boolean,
    games: List<GameAppInfo>,
    baseline: GameBaseline?,
    whitelist: Set<String>,
    isBusy: Boolean,
    onEnableGameMode: (GameAppInfo) -> Unit,
    onExitGameMode: () -> Unit,
    onToggleWhitelist: (String) -> Unit
) {
    var whitelistInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (baseline != null) {
            item {
                FlatSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Game Mode Active",
                                style = MaterialTheme.typography.titleMedium,
                                color = StatusOk
                            )
                            Text(
                                text = "Target: ${baseline.activeGamePackage}\nSaved zen=${baseline.previousZenMode}, refresh=${baseline.previousPeakRefreshRate.ifBlank { "default" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onExitGameMode,
                            enabled = shizukuReady && !isBusy,
                            modifier = Modifier.testTag("exit_game_mode_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Exit & Restore")
                        }
                    }
                }
            }
        }

        item {
            FlatSectionCard {
                Text(
                    text = "Background Kill Whitelist",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "When whitelist is empty, Game Mode runs `am kill-all`. When packages are listed below, System Control skips whitelisted apps using selective `am kill`.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = whitelistInput,
                        onValueChange = { whitelistInput = it },
                        placeholder = { Text("com.discord / com.whatsapp") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            val pkg = whitelistInput.trim()
                            if (pkg.isNotEmpty()) {
                                onToggleWhitelist(pkg)
                                whitelistInput = ""
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add to whitelist")
                    }
                }
                if (whitelist.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        whitelist.forEach { pkg ->
                            AssistChip(
                                onClick = { onToggleWhitelist(pkg) },
                                label = { Text(pkg) },
                                trailingIcon = {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove $pkg", modifier = Modifier.size(14.dp))
                                }
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Installed Games (${games.size})",
                style = MaterialTheme.typography.titleMedium
            )
            if (!shizukuReady) {
                Text(
                    text = "Connect Shizuku to toggle DND, refresh rate, and background kill.",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarn
                )
            }
        }

        if (games.isEmpty()) {
            item {
                FlatSectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "No apps marked CATEGORY_GAME found on this device.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        } else {
            items(games, key = { it.packageName }) { game ->
                val isActive = baseline?.activeGamePackage == game.packageName
                FlatSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyAppIcon(
                            packageName = game.packageName,
                            contentDescription = game.label
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = game.label,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = game.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else if (isActive) {
                            OutlinedButton(
                                onClick = onExitGameMode,
                                enabled = shizukuReady
                            ) {
                                Text("Exit")
                            }
                        } else {
                            Button(
                                onClick = { onEnableGameMode(game) },
                                enabled = shizukuReady && baseline == null
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Boost")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetBlockerTab(
    games: List<GameAppInfo>,
    dnsRules: List<GameDnsRule>,
    vpnRunning: Boolean,
    blockedCount: Int,
    blockedEvents: List<DnsBlockedEvent>,
    onAddDomainRule: (GameAppInfo, String, Boolean) -> Unit,
    onRemoveDomainRule: (String, String, Boolean) -> Unit,
    onStartVpn: () -> Unit,
    onStopVpn: () -> Unit
) {
    val context = LocalContext.current
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onStartVpn()
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val fallbackTarget = remember { GameAppInfo("global.dns.rules", "All / Custom Rules") }
    val selectableGames = remember(games) { games + fallbackTarget }
    var selectedGame by remember(selectableGames) { mutableStateOf(selectableGames.first()) }
    var domainInput by remember { mutableStateOf("") }
    var isWhitelistInput by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FlatSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "DNS-level limitation",
                        tint = StatusWarn
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "DNS-level only: blocks hostname lookups via NXDOMAIN, does not block direct IP connections.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VpnLock,
                            contentDescription = "DNS VPN Status",
                            tint = if (vpnRunning) StatusOk else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (vpnRunning) "DNS Blocker Running" else "DNS Blocker Off",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Blocked queries: $blockedCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = vpnRunning,
                        onCheckedChange = { wantOn ->
                            if (wantOn) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                val prepareIntent = VpnService.prepare(context)
                                if (prepareIntent != null) {
                                    vpnPermissionLauncher.launch(prepareIntent)
                                } else {
                                    onStartVpn()
                                }
                            } else {
                                onStopVpn()
                            }
                        },
                        modifier = Modifier.testTag("vpn_toggle_switch")
                    )
                }
            }
        }

        item {
            FlatSectionCard {
                Text(
                    text = "Add Domain Rule",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    selectableGames.forEach { g ->
                        FilterChip(
                            selected = selectedGame.packageName == g.packageName,
                            onClick = { selectedGame = g },
                            label = { Text(g.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isWhitelistInput,
                        onClick = { isWhitelistInput = false },
                        label = { Text("Blacklist (NXDOMAIN)") }
                    )
                    FilterChip(
                        selected = isWhitelistInput,
                        onClick = { isWhitelistInput = true },
                        label = { Text("Whitelist (Allow)") }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        placeholder = { Text("*.cdn.game.com or auth.game.com") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dns_domain_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onAddDomainRule(selectedGame, domainInput, isWhitelistInput)
                            domainInput = ""
                        },
                        modifier = Modifier.testTag("add_dns_rule_button")
                    ) {
                        Text("Add")
                    }
                }
            }
        }

        if (dnsRules.isNotEmpty()) {
            item {
                Text(
                    text = "Configured Domain Rules",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(dnsRules, key = { it.gamePackage }) { rule ->
                FlatSectionCard {
                    Text(
                        text = rule.gameLabel,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (rule.blacklist.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Blacklist",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusError
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rule.blacklist.forEach { domain ->
                                AssistChip(
                                    onClick = { onRemoveDomainRule(rule.gamePackage, domain, false) },
                                    label = { Text(domain) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(14.dp))
                                    },
                                    trailingIcon = {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove $domain", modifier = Modifier.size(14.dp))
                                    }
                                )
                            }
                        }
                    }
                    if (rule.whitelist.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Whitelist",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusOk
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rule.whitelist.forEach { domain ->
                                AssistChip(
                                    onClick = { onRemoveDomainRule(rule.gamePackage, domain, true) },
                                    label = { Text(domain) },
                                    trailingIcon = {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove $domain", modifier = Modifier.size(14.dp))
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (blockedEvents.isNotEmpty()) {
            item {
                Text(
                    text = "Recent NXDOMAIN Blocks",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(blockedEvents.take(15)) { ev ->
                FlatSectionCard {
                    Text(
                        text = ev.domain,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = StatusError
                    )
                    Text(
                        text = ev.matchedRule,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
