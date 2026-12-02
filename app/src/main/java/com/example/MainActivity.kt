package com.example

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.SystemControlViewModel
import com.example.ui.UiFeedback
import com.example.ui.components.ShizukuDisconnectedDialog
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GameScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.ModsScreen
import com.example.ui.screens.PermissionsScreen
import com.example.ui.theme.SystemControlTheme

object Routes {
    const val DASHBOARD = "dashboard"
    const val APPS = "apps"
    const val PERMISSIONS = "permissions"
    const val GAME = "game"
    const val MODS = "mods"
    const val LOGS = "logs"
}

private data class BottomTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val bottomTabs = listOf(
    BottomTab(Routes.DASHBOARD, "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    BottomTab(Routes.APPS, "Apps", Icons.Filled.Apps, Icons.Outlined.Apps),
    BottomTab(Routes.PERMISSIONS, "Permissions", Icons.Filled.Security, Icons.Outlined.Security),
    BottomTab(Routes.GAME, "Game", Icons.Filled.SportsEsports, Icons.Outlined.SportsEsports),
    BottomTab(Routes.MODS, "Mods", Icons.Filled.Tune, Icons.Outlined.Tune)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SystemControlTheme {
                SystemControlRoot()
            }
        }
    }
}

@Composable
private fun SystemControlRoot(
    viewModel: SystemControlViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val shizukuStatus by viewModel.shizukuStatus.collectAsStateWithLifecycle()
    val disconnectedAlert by viewModel.shizukuDisconnectedAlert.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val isRefreshingMetrics by viewModel.isRefreshingMetrics.collectAsStateWithLifecycle()
    val isBoosting by viewModel.isBoosting.collectAsStateWithLifecycle()
    val boostLogs by viewModel.boostLogs.collectAsStateWithLifecycle()

    val filteredApps by viewModel.filteredApps.collectAsStateWithLifecycle()
    val bloatware by viewModel.bloatwareList.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val appFilter by viewModel.appFilter.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val busyPackage by viewModel.busyPackage.collectAsStateWithLifecycle()

    val permissionAudits by viewModel.permissionAudits.collectAsStateWithLifecycle()
    val isLoadingPermissions by viewModel.isLoadingPermissions.collectAsStateWithLifecycle()

    val games by viewModel.games.collectAsStateWithLifecycle()
    val gameBaseline by viewModel.gameBaseline.collectAsStateWithLifecycle()
    val gameWhitelist by viewModel.gameWhitelist.collectAsStateWithLifecycle()
    val isGameBusy by viewModel.isGameActionBusy.collectAsStateWithLifecycle()
    val dnsRules by viewModel.dnsRules.collectAsStateWithLifecycle()
    val vpnRunning by viewModel.vpnRunning.collectAsStateWithLifecycle()
    val vpnBlockedCount by viewModel.vpnBlockedCount.collectAsStateWithLifecycle()
    val vpnBlockedEvents by viewModel.vpnBlockedEvents.collectAsStateWithLifecycle()

    val isModBusy by viewModel.isModBusy.collectAsStateWithLifecycle()
    val pendingRollback by viewModel.pendingRollback.collectAsStateWithLifecycle()
    val autoRules by viewModel.autoRules.collectAsStateWithLifecycle()
    val autoRuleServiceRunning by viewModel.autoRuleServiceRunning.collectAsStateWithLifecycle()
    val commandLogs by viewModel.commandLogs.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.feedback.collect { event ->
            when (event) {
                is UiFeedback.ToastMessage -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
                is UiFeedback.SnackbarLog -> {
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Long
                    )
                }
            }
        }
    }

    if (disconnectedAlert) {
        ShizukuDisconnectedDialog(
            onReconnect = { viewModel.reconnectShizuku() },
            onDismiss = { viewModel.dismissShizukuDisconnectedAlert() }
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showBottomBar = currentDestination?.route != Routes.LOGS

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomTabs.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == tab.route
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label, maxLines = 1) },
                            modifier = Modifier.testTag("nav_${tab.route}")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(innerPadding),
            enterTransition = {
                fadeIn(animationSpec = tween(180)) +
                    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(180))
            },
            exitTransition = {
                fadeOut(animationSpec = tween(160)) +
                    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(160))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(180)) +
                    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(180))
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(160)) +
                    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(160))
            }
        ) {
            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    shizukuStatus = shizukuStatus,
                    metrics = metrics,
                    isRefreshing = isRefreshingMetrics,
                    isBoosting = isBoosting,
                    boostLogs = boostLogs,
                    onRequestPermission = { viewModel.requestShizukuPermission() },
                    onRefreshMetrics = { viewModel.refreshDashboardMetrics() },
                    onBoostNow = { viewModel.runBoost() },
                    onOpenLogs = { navController.navigate(Routes.LOGS) }
                )
            }
            composable(Routes.APPS) {
                AppsScreen(
                    shizukuStatus = shizukuStatus,
                    apps = filteredApps,
                    bloatware = bloatware,
                    searchQuery = searchQuery,
                    selectedFilter = appFilter,
                    isLoading = isLoadingApps,
                    busyPackage = busyPackage,
                    onLoadApps = { viewModel.loadApps(it) },
                    onSearchChange = { viewModel.updateSearchQuery(it) },
                    onFilterChange = { viewModel.updateAppFilter(it) },
                    onToggleFreeze = { viewModel.toggleFreeze(it) },
                    onToggleDisable = { viewModel.toggleDisable(it) },
                    onForceStop = { viewModel.forceStopApp(it) },
                    onClearCache = { viewModel.clearAppCache(it) },
                    onBackupApk = { viewModel.backupAppApk(it) },
                    onUninstallBloatware = { viewModel.uninstallBloatware(it) },
                    onRestoreBloatware = { viewModel.restoreBloatware(it) }
                )
            }
            composable(Routes.PERMISSIONS) {
                PermissionsScreen(
                    shizukuStatus = shizukuStatus,
                    audits = permissionAudits,
                    isLoading = isLoadingPermissions,
                    busyPackage = busyPackage,
                    onLoadPermissions = { viewModel.loadPermissions() },
                    onRevokePermission = { pkg, perm -> viewModel.revokePermission(pkg, perm) }
                )
            }
            composable(Routes.GAME) {
                GameScreen(
                    shizukuStatus = shizukuStatus,
                    games = games,
                    gameBaseline = gameBaseline,
                    gameWhitelist = gameWhitelist,
                    isGameBusy = isGameBusy,
                    dnsRules = dnsRules,
                    vpnRunning = vpnRunning,
                    vpnBlockedCount = vpnBlockedCount,
                    vpnBlockedEvents = vpnBlockedEvents,
                    onLoadGames = { viewModel.loadGames() },
                    onEnableGameMode = { viewModel.enableGameMode(it) },
                    onExitGameMode = { viewModel.exitGameMode() },
                    onToggleWhitelist = { viewModel.toggleGameWhitelist(it) },
                    onAddDomainRule = { g, d, w -> viewModel.addDomainToGameRule(g, d, w) },
                    onRemoveDomainRule = { pkg, d, w -> viewModel.removeDomainFromGameRule(pkg, d, w) },
                    onStartVpn = { viewModel.startDnsVpn() },
                    onStopVpn = { viewModel.stopDnsVpn() }
                )
            }
            composable(Routes.MODS) {
                ModsScreen(
                    shizukuStatus = shizukuStatus,
                    isModBusy = isModBusy,
                    pendingRollback = pendingRollback,
                    autoRules = autoRules,
                    autoRuleServiceRunning = autoRuleServiceRunning,
                    onApplyDpi = { viewModel.applyDpiMod(it) },
                    onResetDpi = { viewModel.resetDpiMod() },
                    onApplyResolution = { w, h -> viewModel.applyResolutionMod(w, h) },
                    onResetResolution = { viewModel.resetResolutionMod() },
                    onApplyAnimScale = { viewModel.applyAnimationScale(it) },
                    onTakeScreenshot = { viewModel.takeSilentScreenshot() },
                    onKeepRollback = { viewModel.keepPendingMod() },
                    onRollbackNow = { viewModel.rollbackPendingModNow() },
                    onToggleAutoRuleService = { viewModel.toggleAutoRuleService(it) },
                    onAddAutoRule = { n, t, a -> viewModel.addAutoRule(n, t, a) },
                    onToggleAutoRuleEnabled = { viewModel.toggleAutoRuleEnabled(it) },
                    onDeleteAutoRule = { viewModel.deleteAutoRule(it) }
                )
            }
            composable(Routes.LOGS) {
                LogsScreen(
                    logs = commandLogs,
                    onBack = { navController.popBackStack() },
                    onClear = { viewModel.clearLogs() }
                )
            }
        }
    }
}
