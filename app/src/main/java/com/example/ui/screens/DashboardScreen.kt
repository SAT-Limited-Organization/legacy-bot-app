package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BotDeployment
import com.example.data.ConnectionStatus
import com.example.data.RepoTelemetry
import com.example.ui.components.BotEndpointMonitorCard
import com.example.ui.components.EndpointFilterStrip
import com.example.ui.components.EndpointStatusFilter
import com.example.ui.components.FleetStatusMonitorCard
import com.example.ui.components.QuickEndpointEditDialog
import com.example.ui.viewmodels.UiState
import com.example.util.openSafeExternalUrl

@Composable
fun DashboardScreen(
    deploymentsState: UiState<List<BotDeployment>>,
    repoTelemetry: RepoTelemetry,
    probeInProgress: Boolean,
    probingDeploymentIds: Set<String>,
    onRefreshRepo: () -> Unit,
    onCreateNew: () -> Unit,
    onEditDeployment: (BotDeployment) -> Unit,
    onOpenConnector: (BotDeployment) -> Unit,
    onQuickProbe: (BotDeployment) -> Unit,
    onPingAllEndpoints: () -> Unit,
    onQuickUpdateEndpoint: (BotDeployment, String, ConnectionStatus, Boolean) -> Unit,
    onDeleteDeployment: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var pendingDelete by remember { mutableStateOf<BotDeployment?>(null) }
    var editingEndpointTarget by remember { mutableStateOf<BotDeployment?>(null) }
    var statusFilter by remember { mutableStateOf(EndpointStatusFilter.ALL) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .testTag("dashboard_lazy_column"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                RepoHeroCard(
                    telemetry = repoTelemetry,
                    onRefresh = onRefreshRepo,
                    onOpenGithub = {
                        openSafeExternalUrl(context, repoTelemetry.htmlUrl, onNotify)
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bot Endpoints & Status",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Monitor live health and manage WhatsApp bot URLs",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onCreateNew,
                        modifier = Modifier.testTag("dashboard_new_bot_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.new_deployment))
                    }
                }
            }

            when (deploymentsState) {
                is UiState.Loading -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Syncing deployments from Firestore...")
                            }
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = deploymentsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                is UiState.Success -> {
                    val items = deploymentsState.data
                    if (items.isEmpty()) {
                        item {
                            EmptyDeploymentsCard(onCreateNew = onCreateNew)
                        }
                    } else {
                        item {
                            FleetStatusMonitorCard(
                                deployments = items,
                                isFleetProbing = probeInProgress && probingDeploymentIds.isNotEmpty(),
                                onPingAll = onPingAllEndpoints
                            )
                        }

                        item {
                            EndpointFilterStrip(
                                deployments = items,
                                selectedFilter = statusFilter,
                                onSelectFilter = { statusFilter = it }
                            )
                        }

                        val filteredItems = items.filter { dep ->
                            val status = ConnectionStatus.fromRaw(dep.connectionStatus)
                            when (statusFilter) {
                                EndpointStatusFilter.ALL -> true
                                EndpointStatusFilter.CONNECTED -> status == ConnectionStatus.CONNECTED
                                EndpointStatusFilter.PAIRING -> status == ConnectionStatus.PAIRING
                                EndpointStatusFilter.DEPLOYING -> status == ConnectionStatus.DEPLOYING
                                EndpointStatusFilter.ISSUES ->
                                    status == ConnectionStatus.OFFLINE || status == ConnectionStatus.ERROR
                            }
                        }

                        if (filteredItems.isEmpty()) {
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "No bot endpoints match '${statusFilter.label}'.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { statusFilter = EndpointStatusFilter.ALL }) {
                                            Text("Show All")
                                        }
                                    }
                                }
                            }
                        } else {
                            items(filteredItems, key = { it.id }) { deployment ->
                                BotEndpointMonitorCard(
                                    deployment = deployment,
                                    isProbingThisNode = deployment.id in probingDeploymentIds,
                                    isAnyProbeRunning = probeInProgress,
                                    onOpenConnector = { onOpenConnector(deployment) },
                                    onQuickProbe = { onQuickProbe(deployment) },
                                    onQuickEditEndpoint = { editingEndpointTarget = deployment },
                                    onCopyEndpoint = { url ->
                                        clipboard.setText(AnnotatedString(url))
                                        onNotify("Copied endpoint URL.")
                                    },
                                    onOpenEndpointUrl = { url ->
                                        openSafeExternalUrl(context, url, onNotify)
                                    },
                                    onEditConfig = { onEditDeployment(deployment) },
                                    onDelete = { pendingDelete = deployment }
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    editingEndpointTarget?.let { target ->
        QuickEndpointEditDialog(
            deployment = target,
            onDismiss = { editingEndpointTarget = null },
            onSave = { newUrl, newStatus, probeAfterSave ->
                onQuickUpdateEndpoint(target, newUrl, newStatus, probeAfterSave)
                editingEndpointTarget = null
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete deployment?") },
            text = {
                Text("Remove '${target.name}' from your cloud workspace? Your live server won't be stopped, only this saved profile.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDeployment(target.id)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun RepoHeroCard(
    telemetry: RepoTelemetry,
    onRefresh: () -> Unit,
    onOpenGithub: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
                    .clip(MaterialTheme.shapes.large)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_banner_1796910458758),
                    contentDescription = "Legacy-MD repository banner",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = telemetry.fullName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = telemetry.description.ifBlank { "Baileys Multi-Device WhatsApp Bot" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("refresh_repo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh GitHub repository metadata",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TelemetryChip(
                        icon = Icons.Default.Star,
                        text = if (telemetry.isLiveFetched) "${telemetry.stars} stars" else "GitHub"
                    )
                    TelemetryChip(
                        icon = Icons.Default.ForkRight,
                        text = if (telemetry.isLiveFetched) "${telemetry.forks} forks" else telemetry.defaultBranch
                    )
                }
                OutlinedButton(
                    onClick = onOpenGithub,
                    modifier = Modifier.testTag("open_github_repo_button")
                ) {
                    Text("Repo", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryChip(
    icon: ImageVector,
    text: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EmptyDeploymentsCard(
    onCreateNew: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Text(
                text = stringResource(R.string.empty_deployments_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.empty_deployments_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onCreateNew,
                modifier = Modifier.testTag("empty_create_bot_button")
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Configure Legacy-MD Bot")
            }
        }
    }
}
