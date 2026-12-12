package com.example.ui.screens

import android.graphics.BitmapFactory
import com.example.util.openSafeExternalUrl
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.CloudDone
import com.example.data.BotDeployment
import com.example.data.ConnectionStatus
import com.example.data.ConnectorProbeResult
import com.example.data.DeploymentArtifactGenerator
import com.example.data.SessionConnectorMode
import com.example.ui.components.DualSessionConnectorSection
import com.example.ui.components.PairPortalDialog
import com.example.ui.components.SelectedEndpointStatusBanner

@Composable
fun ConnectorScreen(
    deployments: List<BotDeployment>,
    selectedDeploymentId: String?,
    probeInProgress: Boolean,
    isSaving: Boolean,
    lastProbeResult: ConnectorProbeResult?,
    qrImageBytes: ByteArray?,
    connectorLogs: List<ConnectorProbeResult>,
    onSelectDeployment: (String?) -> Unit,
    onProbeEndpoint: (deploymentId: String?, endpointUrl: String, path: String) -> Unit,
    onSaveEndpointUrl: (deployment: BotDeployment, newUrl: String) -> Unit,
    onRequestPairingCode: (deploymentId: String?, endpointUrl: String, pairingPath: String, phone: String) -> Unit,
    onFetchQrCode: (deploymentId: String?, endpointUrl: String, qrPath: String) -> Unit,
    onSaveSessionConnectors: (deploymentId: String?, mode: SessionConnectorMode, sessionId: String, credentialsJson: String) -> Unit,
    onPushSessionToBot: (deploymentId: String?, endpointUrl: String, sessionPath: String, mode: SessionConnectorMode, sessionId: String, credentialsJson: String) -> Unit,
    onDispatchWebhook: (endpointUrl: String, path: String, method: String, jsonBody: String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val selectedDeployment = deployments.firstOrNull { it.id == selectedDeploymentId } ?: deployments.firstOrNull()

    var endpointUrl by remember(selectedDeployment?.id) {
        mutableStateOf(
            selectedDeployment?.endpointUrl?.ifBlank { DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL }
                ?: DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL
        )
    }
    var probePath by remember { mutableStateOf("/") }
    var phoneNumber by remember(selectedDeployment?.id) {
        mutableStateOf(selectedDeployment?.ownerNumber ?: "")
    }
    var linkingMode by remember { mutableIntStateOf(0) } // 0 = Character Pair Code, 1 = QR Code
    var pairingPath by remember { mutableStateOf("/code") }
    var qrPath by remember { mutableStateOf("/qr") }
    var pairServerUrl by remember { mutableStateOf(DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL) }
    var showPairPortal by remember { mutableStateOf(false) }

    val qrBitmap = remember(qrImageBytes) {
        qrImageBytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        }
    }

    var sessionConnectorMode by remember(selectedDeployment?.id) {
        mutableStateOf(
            SessionConnectorMode.fromRaw(
                selectedDeployment?.sessionConnectorMode ?: SessionConnectorMode.BASE64.name
            )
        )
    }
    var sessionId by remember(selectedDeployment?.id) {
        mutableStateOf(selectedDeployment?.sessionId ?: "")
    }
    var credentialsJson by remember(selectedDeployment?.id) {
        mutableStateOf(selectedDeployment?.credentialsJson ?: "")
    }
    var sessionPushPath by remember { mutableStateOf("/api/session") }

    var webhookPath by remember { mutableStateOf("/api/status") }
    var webhookMethod by remember { mutableStateOf("GET") }
    var webhookBody by remember { mutableStateOf("{\"command\":\"ping\"}") }

    LaunchedEffect(selectedDeployment?.id) {
        if (selectedDeployment != null) {
            if (selectedDeployment.endpointUrl.isNotBlank()) {
                endpointUrl = selectedDeployment.endpointUrl
            }
            if (selectedDeployment.ownerNumber.isNotBlank()) {
                phoneNumber = selectedDeployment.ownerNumber
            }
            sessionConnectorMode = SessionConnectorMode.fromRaw(selectedDeployment.sessionConnectorMode)
            sessionId = selectedDeployment.sessionId
            credentialsJson = selectedDeployment.credentialsJson
        }
    }

    if (showPairPortal) {
        PairPortalDialog(
            url = pairServerUrl.ifBlank { DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL },
            initialRoute = if (linkingMode == 1) qrPath else "/",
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
                Column {
                    Text(
                        text = "Bot Endpoint & Pair Connector",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Obtain pairing codes from legacy-bot-pair-code.onrender.com or probe your deployed Legacy-MD server.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (probeInProgress) {
                item {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (deployments.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        deployments.forEach { dep ->
                            FilterChip(
                                selected = dep.id == selectedDeployment?.id,
                                onClick = {
                                    onSelectDeployment(dep.id)
                                    endpointUrl = dep.endpointUrl.ifBlank {
                                        DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL
                                    }
                                    if (dep.ownerNumber.isNotBlank()) phoneNumber = dep.ownerNumber
                                },
                                label = { Text(dep.name) }
                            )
                        }
                    }
                }

                selectedDeployment?.let { active ->
                    item {
                        SelectedEndpointStatusBanner(
                            deployment = active,
                            onOpenUrl = { url -> openSafeExternalUrl(context, url, onNotify) },
                            onCopyUrl = { onNotify("Copied endpoint URL.") }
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
                                text = "1. QR & Character Pair Obtainer",
                                style = MaterialTheme.typography.titleMedium
                            )
                            AssistChip(
                                onClick = {
                                    pairServerUrl = DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL
                                    onNotify("Using official Legacy-MD pair site")
                                },
                                label = { Text("Official Site") }
                            )
                        }
                        Text(
                            text = "Obtain a scannable WhatsApp QR code or 8-character pairing code from ${DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = linkingMode == 0,
                                onClick = { linkingMode = 0 },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                icon = { Icon(Icons.Default.Password, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            ) {
                                Text("Character Pair")
                            }
                            SegmentedButton(
                                selected = linkingMode == 1,
                                onClick = { linkingMode = 1 },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                icon = { Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            ) {
                                Text("QR Code")
                            }
                        }
                        OutlinedTextField(
                            value = pairServerUrl,
                            onValueChange = { pairServerUrl = it },
                            label = { Text("Pair Obtainer Server URL") },
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("connector_pair_site_input")
                        )

                        if (linkingMode == 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = phoneNumber,
                                    onValueChange = { phoneNumber = it },
                                    label = { Text("WhatsApp Number") },
                                    placeholder = { Text("263771234567") },
                                    leadingIcon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(2f)
                                        .testTag("connector_phone_input")
                                )
                                OutlinedTextField(
                                    value = pairingPath,
                                    onValueChange = { pairingPath = it },
                                    label = { Text("Pair Route") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Button(
                                onClick = {
                                    onRequestPairingCode(
                                        selectedDeployment?.id,
                                        pairServerUrl,
                                        pairingPath,
                                        phoneNumber
                                    )
                                },
                                enabled = !probeInProgress,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("connector_pair_button")
                            ) {
                                Text("Get Character Pair Code")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = qrPath,
                                    onValueChange = { qrPath = it },
                                    label = { Text("QR Route") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        onFetchQrCode(
                                            selectedDeployment?.id,
                                            pairServerUrl,
                                            qrPath
                                        )
                                    },
                                    enabled = !probeInProgress,
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("connector_fetch_qr_button")
                                ) {
                                    Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Fetch QR")
                                }
                            }
                            if (qrBitmap != null) {
                                Surface(
                                    color = Color.White,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "Scannable WhatsApp pairing QR code",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(220.dp)
                                            .background(Color.White)
                                            .padding(12.dp)
                                    )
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
                                    .testTag("open_pair_portal_button")
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (linkingMode == 1) "Open QR Portal" else "Open Pair Portal")
                            }
                            OutlinedButton(
                                onClick = {
                                    val target = pairServerUrl.ifBlank { DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL }
                                    openSafeExternalUrl(context, target, onNotify)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Browser")
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }

                        lastProbeResult?.extractedPairingCode?.let { code ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "PAIRING CODE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = code,
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(code))
                                            onNotify("Copied pairing code $code")
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Copy pairing code",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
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
                            text = "2. WhatsApp Session Connectors",
                            style = MaterialTheme.typography.titleMedium
                        )
                        DualSessionConnectorSection(
                            mode = sessionConnectorMode,
                            sessionId = sessionId,
                            credentialsJson = credentialsJson,
                            onModeChange = { sessionConnectorMode = it },
                            onSessionIdChange = { sessionId = it },
                            onCredentialsJsonChange = { credentialsJson = it },
                            onNotify = onNotify
                        )
                        Button(
                            onClick = {
                                onSaveSessionConnectors(
                                    selectedDeployment?.id,
                                    sessionConnectorMode,
                                    sessionId,
                                    credentialsJson
                                )
                            },
                            enabled = !isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_session_connectors_button")
                        ) {
                            Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (selectedDeployment != null) {
                                    "Save Session Connectors to ${selectedDeployment.name}"
                                } else {
                                    "Save Session Connectors as New Cloud Node"
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = sessionPushPath,
                                onValueChange = { sessionPushPath = it },
                                label = { Text("Bot Session Route") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    onPushSessionToBot(
                                        selectedDeployment?.id,
                                        endpointUrl,
                                        sessionPushPath,
                                        sessionConnectorMode,
                                        sessionId,
                                        credentialsJson
                                    )
                                },
                                enabled = !probeInProgress,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("push_session_to_bot_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Push to Bot")
                            }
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
                            text = "3. Deployed Bot Health Probe",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = endpointUrl,
                            onValueChange = { endpointUrl = it },
                            label = { Text("Legacy-MD Server URL") },
                            placeholder = { Text(DeploymentArtifactGenerator.OFFICIAL_PAIR_SITE_URL) },
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("connector_url_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = probePath,
                                onValueChange = { probePath = it },
                                label = { Text("Health Path") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    onProbeEndpoint(selectedDeployment?.id, endpointUrl, probePath)
                                },
                                enabled = !probeInProgress,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("connector_probe_button")
                            ) {
                                Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Probe")
                            }
                        }
                        if (selectedDeployment != null && endpointUrl.trim() != selectedDeployment.endpointUrl.trim()) {
                            OutlinedButton(
                                onClick = { onSaveEndpointUrl(selectedDeployment, endpointUrl) },
                                enabled = !isSaving,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("connector_save_url_button")
                            ) {
                                Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save URL to ${selectedDeployment.name}")
                            }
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
                            text = "4. Webhook & Command Dispatch Tester",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SingleChoiceSegmentedButtonRow {
                                listOf("GET", "POST").forEachIndexed { idx, m ->
                                    SegmentedButton(
                                        selected = webhookMethod == m,
                                        onClick = { webhookMethod = m },
                                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2)
                                    ) {
                                        Text(m)
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = webhookPath,
                                onValueChange = { webhookPath = it },
                                label = { Text("Route") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (webhookMethod == "POST") {
                            OutlinedTextField(
                                value = webhookBody,
                                onValueChange = { webhookBody = it },
                                label = { Text("JSON Body") },
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onDispatchWebhook(endpointUrl, webhookPath, webhookMethod, webhookBody)
                            },
                            enabled = !probeInProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("connector_dispatch_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send $webhookMethod Request")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Live Telemetry Console",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (connectorLogs.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No requests sent yet. Probe your Legacy-MD server URL or request a pairing code above to inspect live HTTP status and latency.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(connectorLogs) { log ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (log.statusCode > 0) "HTTP ${log.statusCode} • ${log.latencyMs}ms" else "FAILED • ${log.latencyMs}ms",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (log.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = log.timestampLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = log.urlTested,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = log.bodySnippet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }
}
