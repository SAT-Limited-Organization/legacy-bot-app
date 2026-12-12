package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BotDeployment
import com.example.data.ConnectionStatus
import com.example.data.HostingPlatform
import com.example.data.SessionCodec
import com.example.data.SessionConnectorMode
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class EndpointStatusFilter(val label: String) {
    ALL("All"),
    CONNECTED("Connected"),
    PAIRING("Pairing"),
    DEPLOYING("Deploying"),
    ISSUES("Offline / Error")
}

@Composable
fun statusColorsFor(status: ConnectionStatus): Pair<Color, Color> = when (status) {
    ConnectionStatus.CONNECTED ->
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    ConnectionStatus.PAIRING ->
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    ConnectionStatus.DEPLOYING ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ConnectionStatus.ERROR ->
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    ConnectionStatus.OFFLINE ->
        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun statusAccentFor(status: ConnectionStatus): Color = when (status) {
    ConnectionStatus.CONNECTED -> MaterialTheme.colorScheme.primary
    ConnectionStatus.PAIRING -> MaterialTheme.colorScheme.secondary
    ConnectionStatus.DEPLOYING -> MaterialTheme.colorScheme.tertiary
    ConnectionStatus.ERROR -> MaterialTheme.colorScheme.error
    ConnectionStatus.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun StatusBadgePill(
    status: ConnectionStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = statusColorsFor(status)
    val accent = statusAccentFor(status)
    val shouldPulse = status == ConnectionStatus.CONNECTED ||
        status == ConnectionStatus.PAIRING ||
        status == ConnectionStatus.DEPLOYING

    val dotAlpha = if (shouldPulse) {
        val transition = rememberInfiniteTransition(label = "status_pulse")
        val animated by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )
        animated
    } else {
        1f
    }

    Surface(
        color = bg,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelMedium,
                color = fg
            )
        }
    }
}

@Composable
fun FleetStatusMonitorCard(
    deployments: List<BotDeployment>,
    isFleetProbing: Boolean,
    onPingAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalCount = deployments.size
    val onlineCount = deployments.count { ConnectionStatus.fromRaw(it.connectionStatus) == ConnectionStatus.CONNECTED }
    val pairingCount = deployments.count { ConnectionStatus.fromRaw(it.connectionStatus) == ConnectionStatus.PAIRING }
    val deployingCount = deployments.count { ConnectionStatus.fromRaw(it.connectionStatus) == ConnectionStatus.DEPLOYING }
    val issueCount = deployments.count {
        val st = ConnectionStatus.fromRaw(it.connectionStatus)
        st == ConnectionStatus.OFFLINE || st == ConnectionStatus.ERROR
    }
    val endpointCount = deployments.count { it.endpointUrl.isNotBlank() }
    val latencySamples = deployments.mapNotNull { dep -> dep.lastLatencyMs.takeIf { it > 0L } }
    val avgLatencyMs = if (latencySamples.isEmpty()) null else latencySamples.average().toLong()
    val uptimeFraction = if (totalCount == 0) 0f else onlineCount.toFloat() / totalCount.toFloat()

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Radar,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Deployment Status",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append("$onlineCount/$totalCount online")
                            append(" • ")
                            append(avgLatencyMs?.let { "${it}ms avg" } ?: "Awaiting ping")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onPingAll,
                    enabled = endpointCount > 0 && !isFleetProbing,
                    modifier = Modifier.testTag("fleet_ping_all_button")
                ) {
                    if (isFleetProbing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Probing...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ping All")
                    }
                }
            }

            // Fleet health ratio bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            ) {
                if (uptimeFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(uptimeFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FleetMetricTile(
                    label = "Online",
                    value = onlineCount.toString(),
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                FleetMetricTile(
                    label = "Pairing",
                    value = pairingCount.toString(),
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                FleetMetricTile(
                    label = "Deploy",
                    value = deployingCount.toString(),
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
                FleetMetricTile(
                    label = "Offline",
                    value = issueCount.toString(),
                    accentColor = if (issueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FleetMetricTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accentColor
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun EndpointFilterStrip(
    deployments: List<BotDeployment>,
    selectedFilter: EndpointStatusFilter,
    onSelectFilter: (EndpointStatusFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        EndpointStatusFilter.entries.forEach { filter ->
            val count = when (filter) {
                EndpointStatusFilter.ALL -> deployments.size
                EndpointStatusFilter.CONNECTED -> deployments.count { ConnectionStatus.fromRaw(it.connectionStatus) == ConnectionStatus.CONNECTED }
                EndpointStatusFilter.PAIRING -> deployments.count { ConnectionStatus.fromRaw(it.connectionStatus) == ConnectionStatus.PAIRING }
                EndpointStatusFilter.DEPLOYING -> deployments.count { ConnectionStatus.fromRaw(it.connectionStatus) == ConnectionStatus.DEPLOYING }
                EndpointStatusFilter.ISSUES -> deployments.count {
                    val st = ConnectionStatus.fromRaw(it.connectionStatus)
                    st == ConnectionStatus.OFFLINE || st == ConnectionStatus.ERROR
                }
            }
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onSelectFilter(filter) },
                label = { Text("${filter.label} ($count)") },
                modifier = Modifier.testTag("endpoint_filter_${filter.name.lowercase()}")
            )
        }
    }
}

@Composable
fun BotEndpointMonitorCard(
    deployment: BotDeployment,
    isProbingThisNode: Boolean,
    isAnyProbeRunning: Boolean,
    onOpenConnector: () -> Unit,
    onQuickProbe: () -> Unit,
    onQuickEditEndpoint: () -> Unit,
    onCopyEndpoint: (String) -> Unit,
    onOpenEndpointUrl: (String) -> Unit,
    onEditConfig: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val platform = HostingPlatform.fromRaw(deployment.platform)
    val status = ConnectionStatus.fromRaw(deployment.connectionStatus)
    val borderColor = when (status) {
        ConnectionStatus.CONNECTED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        ConnectionStatus.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = 0.50f)
        ConnectionStatus.PAIRING -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val diagnostics = remember(deployment.sessionId, deployment.credentialsJson) {
        SessionCodec.diagnose(deployment.sessionId, deployment.credentialsJson)
    }
    val connectorMode = SessionConnectorMode.fromRaw(deployment.sessionConnectorMode)
    val timestampHint = remember(deployment.updatedAt) { formatTimestampLabel(deployment.updatedAt) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        border = BorderStroke(1.dp, borderColor),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .testTag("deployment_card_${deployment.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Node identity + Status pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = deployment.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(platform.displayName)
                            append(" • '${deployment.prefix}' • ${deployment.botMode}")
                            if (deployment.ownerNumber.isNotBlank()) {
                                append(" • ${deployment.ownerNumber}")
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadgePill(status = status)
            }

            // Endpoint URL Management Well
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, end = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ENDPOINT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (deployment.lastLatencyMs > 0L) {
                                val latencyColor = when {
                                    deployment.lastLatencyMs < 400L -> MaterialTheme.colorScheme.primary
                                    deployment.lastLatencyMs < 1200L -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.error
                                }
                                Surface(
                                    color = latencyColor.copy(alpha = 0.14f),
                                    shape = MaterialTheme.shapes.extraSmall
                                ) {
                                    Text(
                                        text = "${deployment.lastLatencyMs}ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = latencyColor,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onQuickEditEndpoint,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("quick_edit_endpoint_${deployment.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit endpoint URL",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (deployment.endpointUrl.isNotBlank()) {
                                IconButton(
                                    onClick = { onCopyEndpoint(deployment.endpointUrl) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy endpoint URL",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onOpenEndpointUrl(deployment.endpointUrl) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = "Open endpoint in browser",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = deployment.endpointUrl.ifBlank { "No endpoint URL set — tap edit to attach" },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (deployment.endpointUrl.isBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.secondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = buildString {
                            append("Session (${connectorMode.shortLabel}): ${diagnostics.summaryLabel}")
                            if (diagnostics.linkedAccountLabel.isNotBlank()) {
                                append(" • ${diagnostics.linkedAccountLabel}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (diagnostics.hasBase64 || diagnostics.hasCredsJson) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = deployment.lastPingMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (timestampHint.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = timestampHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Primary Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onOpenConnector,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Hub,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Connect")
                }

                OutlinedButton(
                    onClick = onQuickProbe,
                    enabled = !isAnyProbeRunning && deployment.endpointUrl.isNotBlank(),
                    modifier = Modifier.testTag("ping_node_${deployment.id}")
                ) {
                    if (isProbingThisNode) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pinging")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ping")
                    }
                }

                IconButton(
                    onClick = onEditConfig,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = "Edit full bot config",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete deployment",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun QuickEndpointEditDialog(
    deployment: BotDeployment,
    onDismiss: () -> Unit,
    onSave: (newUrl: String, newStatus: ConnectionStatus, probeAfterSave: Boolean) -> Unit
) {
    var endpointUrl by remember(deployment.id) { mutableStateOf(deployment.endpointUrl) }
    var selectedStatus by remember(deployment.id) {
        mutableStateOf(ConnectionStatus.fromRaw(deployment.connectionStatus))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage Endpoint • ${deployment.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = endpointUrl,
                    onValueChange = { if (it.length <= 300) endpointUrl = it },
                    label = { Text("Bot Server URL") },
                    placeholder = { Text("https://my-legacy-md.onrender.com") },
                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_endpoint_url_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Deployment Status",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ConnectionStatus.entries.forEach { st ->
                            FilterChip(
                                selected = selectedStatus == st,
                                onClick = { selectedStatus = st },
                                label = { Text(st.label) },
                                leadingIcon = if (selectedStatus == st) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                } else null
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        onSave(endpointUrl, selectedStatus, false)
                    },
                    modifier = Modifier.testTag("save_quick_endpoint_button")
                ) {
                    Text("Save")
                }
                Button(
                    onClick = {
                        onSave(endpointUrl, selectedStatus, true)
                    },
                    enabled = endpointUrl.isNotBlank(),
                    modifier = Modifier.testTag("save_and_ping_endpoint_button")
                ) {
                    Text("Save & Ping")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SelectedEndpointStatusBanner(
    deployment: BotDeployment,
    onOpenUrl: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val status = ConnectionStatus.fromRaw(deployment.connectionStatus)
    val platform = HostingPlatform.fromRaw(deployment.platform)
    val clipboard = LocalClipboardManager.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = deployment.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${platform.displayName} • ${deployment.lastPingMessage}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadgePill(status = status)
            }

            if (deployment.endpointUrl.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = deployment.endpointUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (deployment.lastLatencyMs > 0L) {
                            Text(
                                text = "${deployment.lastLatencyMs}ms",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(deployment.endpointUrl))
                                onCopyUrl(deployment.endpointUrl)
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy selected endpoint URL",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onOpenUrl(deployment.endpointUrl) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open selected endpoint URL",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTimestampLabel(timestamp: Timestamp?): String {
    val date: Date = timestamp?.toDate() ?: return ""
    return SimpleDateFormat("MMM d, HH:mm", Locale.US).format(date)
}
