package com.example.ui.screens

import com.example.util.openSafeExternalUrl
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.data.BotDeployment
import com.example.data.ConnectionStatus
import com.example.data.DeploymentArtifactGenerator
import com.example.data.HostingPlatform
import com.example.data.SessionConnectorMode
import com.example.ui.components.DualSessionConnectorSection
import com.example.ui.components.PairPortalDialog

@Composable
fun DeployWizardScreen(
    editingDeployment: BotDeployment?,
    isSaving: Boolean,
    onSaveDeployment: (BotDeployment) -> Unit,
    onClearEditing: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var name by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.name ?: "Legacy-MD Primary")
    }
    var platform by remember(editingDeployment?.id) {
        mutableStateOf(HostingPlatform.fromRaw(editingDeployment?.platform ?: HostingPlatform.RENDER.name))
    }
    var endpointUrl by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.endpointUrl ?: "")
    }
    var ownerNumber by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.ownerNumber ?: "")
    }
    var prefix by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.prefix ?: ".")
    }
    var botMode by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.botMode ?: "public")
    }
    var sessionConnectorMode by remember(editingDeployment?.id) {
        mutableStateOf(
            SessionConnectorMode.fromRaw(
                editingDeployment?.sessionConnectorMode ?: SessionConnectorMode.BASE64.name
            )
        )
    }
    var sessionId by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.sessionId ?: "")
    }
    var credentialsJson by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.credentialsJson ?: "")
    }
    var showPairPortal by remember { mutableStateOf(false) }
    var autoRead by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.autoRead ?: false)
    }
    var autoStatusView by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.autoStatusView ?: true)
    }
    var alwaysOnline by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.alwaysOnline ?: true)
    }
    var antiDelete by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.antiDelete ?: false)
    }
    var databaseUrl by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.databaseUrl ?: "")
    }
    var notes by remember(editingDeployment?.id) {
        mutableStateOf(editingDeployment?.notes ?: "")
    }
    var artifactTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(editingDeployment?.id) {
        if (editingDeployment != null) {
            name = editingDeployment.name
            platform = HostingPlatform.fromRaw(editingDeployment.platform)
            endpointUrl = editingDeployment.endpointUrl
            ownerNumber = editingDeployment.ownerNumber
            prefix = editingDeployment.prefix
            botMode = editingDeployment.botMode
            sessionConnectorMode = SessionConnectorMode.fromRaw(editingDeployment.sessionConnectorMode)
            sessionId = editingDeployment.sessionId
            credentialsJson = editingDeployment.credentialsJson
            autoRead = editingDeployment.autoRead
            autoStatusView = editingDeployment.autoStatusView
            alwaysOnline = editingDeployment.alwaysOnline
            antiDelete = editingDeployment.antiDelete
            databaseUrl = editingDeployment.databaseUrl
            notes = editingDeployment.notes
        }
    }

    val draftDeployment = remember(
        editingDeployment?.id, name, platform, endpointUrl, ownerNumber,
        prefix, botMode, sessionConnectorMode, sessionId, credentialsJson,
        autoRead, autoStatusView, alwaysOnline, antiDelete, databaseUrl, notes
    ) {
        (editingDeployment ?: BotDeployment()).copy(
            name = name,
            platform = platform.name,
            endpointUrl = endpointUrl,
            ownerNumber = ownerNumber,
            prefix = prefix.ifBlank { "." },
            botMode = botMode,
            sessionConnectorMode = sessionConnectorMode.name,
            sessionId = sessionId,
            credentialsJson = credentialsJson,
            autoRead = autoRead,
            autoStatusView = autoStatusView,
            alwaysOnline = alwaysOnline,
            antiDelete = antiDelete,
            databaseUrl = databaseUrl,
            connectionStatus = editingDeployment?.connectionStatus ?: ConnectionStatus.DEPLOYING.name,
            notes = notes
        )
    }

    val artifactContent = remember(draftDeployment, artifactTab) {
        when (artifactTab) {
            0 -> DeploymentArtifactGenerator.generateEnvFile(draftDeployment)
            1 -> DeploymentArtifactGenerator.generateDockerCompose(draftDeployment)
            2 -> DeploymentArtifactGenerator.generateShellDeployScript(draftDeployment)
            else -> DeploymentArtifactGenerator.generateCredsJson(draftDeployment)
        }
    }

    if (showPairPortal) {
        PairPortalDialog(
            url = DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL,
            onDismiss = { showPairPortal = false }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (editingDeployment != null) "Edit Bot Deployment" else "Deploy Legacy-MD",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Configure target host, Baileys .env, and generate ready-to-run artifacts.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (editingDeployment != null) {
                        TextButton(onClick = onClearEditing) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New")
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "1. Target Hosting Platform",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HostingPlatform.entries.forEach { target ->
                                FilterChip(
                                    selected = platform == target,
                                    onClick = { platform = target },
                                    label = { Text("${target.displayName} (${target.badge})") },
                                    leadingIcon = if (platform == target) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else null
                                )
                            }
                        }
                        Text(
                            text = platform.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                openSafeExternalUrl(context, platform.deployUrl, onNotify)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Launch ${platform.displayName} Deploy Console")
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "2. Bot Environment & Identity",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        OutlinedTextField(
                            value = name,
                            onValueChange = { if (it.length <= 60) name = it },
                            label = { Text("Bot / Node Name (BOT_NAME)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("deploy_bot_name_input")
                        )

                        OutlinedTextField(
                            value = endpointUrl,
                            onValueChange = { if (it.length <= 300) endpointUrl = it },
                            label = { Text("Deployed Server URL (for Connector)") },
                            placeholder = { Text("https://my-legacy-md.onrender.com") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("deploy_endpoint_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = ownerNumber,
                                onValueChange = { if (it.length <= 30) ownerNumber = it },
                                label = { Text("Owner Number") },
                                placeholder = { Text("263771234567") },
                                singleLine = true,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = prefix,
                                onValueChange = { if (it.length <= 5) prefix = it },
                                label = { Text("Prefix") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Access Mode (MODE)",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            SingleChoiceSegmentedButtonRow {
                                listOf("public", "private").forEachIndexed { idx, mode ->
                                    SegmentedButton(
                                        selected = botMode == mode,
                                        onClick = { botMode = mode },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2)
                                    ) {
                                        Text(mode.replaceFirstChar { it.uppercase() })
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showPairPortal = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("wizard_open_pair_portal_button")
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Get Sessions (Pair Site)")
                            }
                            OutlinedButton(
                                onClick = {
                                    openSafeExternalUrl(
                                        context,
                                        DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL,
                                        onNotify
                                    )
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open pair website in browser", modifier = Modifier.size(16.dp))
                            }
                        }

                        DualSessionConnectorSection(
                            mode = sessionConnectorMode,
                            sessionId = sessionId,
                            credentialsJson = credentialsJson,
                            onModeChange = { sessionConnectorMode = it },
                            onSessionIdChange = { sessionId = it },
                            onCredentialsJsonChange = { credentialsJson = it },
                            onNotify = onNotify
                        )

                        OutlinedTextField(
                            value = databaseUrl,
                            onValueChange = { if (it.length <= 300) databaseUrl = it },
                            label = { Text("DATABASE_URL (Optional MongoDB / Postgres)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        ToggleSettingRow("Auto Read Messages (AUTO_READ)", autoRead) { autoRead = it }
                        ToggleSettingRow("Auto View Status (AUTO_STATUS_VIEW)", autoStatusView) { autoStatusView = it }
                        ToggleSettingRow("Always Online (ALWAYS_ONLINE)", alwaysOnline) { alwaysOnline = it }
                        ToggleSettingRow("Anti-Delete Recovery (ANTI_DELETE)", antiDelete) { antiDelete = it }

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { if (it.length <= 500) notes = it },
                            label = { Text("Deployment Notes") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "3. Generated Config Artifacts",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(artifactContent))
                                    onNotify("Copied artifact to clipboard.")
                                },
                                modifier = Modifier.testTag("copy_artifact_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy generated artifact",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            listOf(".env", "docker", "deploy.sh", "creds.json").forEachIndexed { idx, label ->
                                SegmentedButton(
                                    selected = artifactTab == idx,
                                    onClick = { artifactTab = idx },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = 4)
                                ) {
                                    Text(label, maxLines = 1)
                                }
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = artifactContent,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(12.dp)
                                    .horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = { onSaveDeployment(draftDeployment) },
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_deployment_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.CloudDone, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (editingDeployment != null) "Update Cloud Deployment" else "Save Deployment to Cloud"
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
