package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppPermissionAudit
import com.example.shizuku.ShizukuStatus
import com.example.ui.components.FlatSectionCard
import com.example.ui.components.LazyAppIcon
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionsScreen(
    shizukuStatus: ShizukuStatus,
    audits: List<AppPermissionAudit>,
    isLoading: Boolean,
    busyPackage: String?,
    onLoadPermissions: () -> Unit,
    onRevokePermission: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (audits.isEmpty()) onLoadPermissions()
    }

    val shizukuReady = shizukuStatus == ShizukuStatus.CONNECTED

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("permissions_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Permission Auditor",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Privacy score = granted dangerous permissions",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onLoadPermissions,
                modifier = Modifier.testTag("refresh_permissions_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh permission audit")
            }
        }

        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!shizukuReady) {
            Text(
                text = "Read-only audit active. Connect Shizuku to revoke runtime permissions.",
                style = MaterialTheme.typography.labelSmall,
                color = StatusWarn,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (!isLoading && audits.isEmpty()) {
            BoxEmptyPermissions()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(audits, key = { it.packageName }) { audit ->
                    val isBusy = busyPackage == audit.packageName
                    val scoreColor = when {
                        audit.privacyScore >= 4 -> StatusError
                        audit.privacyScore >= 2 -> StatusWarn
                        else -> StatusOk
                    }

                    FlatSectionCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LazyAppIcon(
                                packageName = audit.packageName,
                                contentDescription = audit.label
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = audit.label,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = audit.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Score ${audit.privacyScore}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = scoreColor
                                    )
                                    Text(
                                        text = if (audit.isSystem) "System" else "User",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            audit.dangerousPermissions.forEach { permItem ->
                                AssistChip(
                                    onClick = {
                                        if (permItem.isRuntimeRevocable) {
                                            onRevokePermission(audit.packageName, permItem.permission)
                                        }
                                    },
                                    enabled = shizukuReady && permItem.isRuntimeRevocable && !isBusy,
                                    label = {
                                        Text(
                                            if (permItem.isRuntimeRevocable) {
                                                "Revoke ${permItem.groupLabel}"
                                            } else {
                                                "${permItem.groupLabel} (Fixed)"
                                            }
                                        )
                                    },
                                    trailingIcon = if (permItem.isRuntimeRevocable) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Revoke ${permItem.groupLabel}",
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxEmptyPermissions() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "No apps with granted dangerous permissions",
            style = MaterialTheme.typography.titleMedium
        )
    }
}
