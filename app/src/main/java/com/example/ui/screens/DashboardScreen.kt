package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.BoostLogLine
import com.example.data.SystemMetrics
import com.example.shizuku.ShizukuStatus
import com.example.ui.components.FlatSectionCard
import com.example.ui.components.ShizukuStatusBanner
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusOk

@Composable
fun DashboardScreen(
    shizukuStatus: ShizukuStatus,
    metrics: SystemMetrics,
    isRefreshing: Boolean,
    isBoosting: Boolean,
    boostLogs: List<BoostLogLine>,
    onRequestPermission: () -> Unit,
    onRefreshMetrics: () -> Unit,
    onBoostNow: () -> Unit,
    onOpenLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shizukuReady = shizukuStatus == ShizukuStatus.CONNECTED

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "System Control",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Offline Shizuku toolkit",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onOpenLogs,
                        modifier = Modifier.testTag("open_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Terminal,
                            contentDescription = "Command Logs",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Logs")
                    }
                    IconButton(
                        onClick = onRefreshMetrics,
                        enabled = !isRefreshing,
                        modifier = Modifier.testTag("refresh_metrics_button")
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Refresh metrics"
                            )
                        }
                    }
                }
            }
        }

        item {
            ShizukuStatusBanner(
                status = shizukuStatus,
                onRequestPermission = onRequestPermission
            )
        }

        item {
            FlatSectionCard {
                Text(
                    text = "RAM Usage",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                val ramFraction = if (metrics.ramTotalMb > 0L) {
                    (metrics.ramUsedMb.toFloat() / metrics.ramTotalMb.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Text(
                    text = "${metrics.ramUsedMb} MB / ${metrics.ramTotalMb} MB",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { ramFraction },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricTile(
                    title = "CPU Load",
                    value = metrics.cpuLoadPercent?.let { "${it.toInt()}%" }
                        ?: if (shizukuReady) "Reading…" else "Needs Shizuku",
                    icon = Icons.Filled.Speed,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "Temperature",
                    value = metrics.tempCelsius?.let { String.format("%.1f °C", it) } ?: "N/A",
                    icon = Icons.Filled.Thermostat,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricTile(
                    title = if (metrics.isCharging) "Battery (Charging)" else "Battery",
                    value = "${metrics.batteryPercent}%",
                    icon = if (metrics.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "Background Apps",
                    value = metrics.backgroundAppCount?.toString()
                        ?: if (shizukuReady) "0" else "Needs Shizuku",
                    icon = Icons.Filled.Apps,
                    modifier = Modifier.weight(1f)
                )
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
                        Text(
                            text = "One-Tap Boost",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (shizukuReady) {
                                "Runs am kill-all, pm trim-caches 999G, sync"
                            } else {
                                "Requires Shizuku connection (disabled in read-only mode)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = onBoostNow,
                        enabled = shizukuReady && !isBoosting,
                        modifier = Modifier.testTag("boost_now_button")
                    ) {
                        if (isBoosting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Boosting…")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Boost Now")
                        }
                    }
                }
            }
        }

        if (boostLogs.isNotEmpty()) {
            item {
                Text(
                    text = "Boost Stream Output",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(boostLogs) { line ->
                FlatSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$ ${line.command}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (line.success) "OK" else "ERR",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (line.success) StatusOk else StatusError
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = line.output,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    FlatSectionCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}
