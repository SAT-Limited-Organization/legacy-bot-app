package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.SessionCodec
import com.example.data.SessionConnectorMode

@Composable
fun DualSessionConnectorSection(
    mode: SessionConnectorMode,
    sessionId: String,
    credentialsJson: String,
    onModeChange: (SessionConnectorMode) -> Unit,
    onSessionIdChange: (String) -> Unit,
    onCredentialsJsonChange: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showSessionId by remember { mutableStateOf(false) }

    val diagnostics = remember(sessionId, credentialsJson) {
        SessionCodec.diagnose(sessionId, credentialsJson)
    }

    val importCredsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader().readText()
                }.orEmpty()
            }.onSuccess { raw ->
                if (raw.isBlank()) {
                    onNotify("Selected file was empty.")
                } else {
                    val pretty = SessionCodec.validateCredsJson(raw).getOrElse { raw.trim() }
                    onCredentialsJsonChange(pretty.take(32_000))
                    if (mode == SessionConnectorMode.BASE64) {
                        onModeChange(if (sessionId.isNotBlank()) SessionConnectorMode.BOTH else SessionConnectorMode.CREDS_FILE)
                    }
                    onNotify("Imported creds.json (${pretty.length} chars).")
                }
            }.onFailure { err ->
                onNotify(err.localizedMessage ?: "Failed to read creds.json file.")
            }
        }
    }

    val exportCredsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val contentToWrite = credentialsJson.trim().ifBlank {
                SessionCodec.decodeDefusedBase64ToCreds(sessionId).getOrNull().orEmpty()
            }
            if (contentToWrite.isBlank()) {
                onNotify("Nothing to export — add creds.json or a valid Defused Base64 ID first.")
                return@rememberLauncherForActivityResult
            }
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(contentToWrite.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onNotify("Saved creds.json file.")
            }.onFailure { err ->
                onNotify(err.localizedMessage ?: "Failed to write creds.json.")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "After linking WhatsApp, you receive 2 session connectors: a Defused Base64 SESSION_ID and a creds.json file. Both connect bot code <-> session ID <-> WhatsApp.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SessionConnectorMode.entries.forEachIndexed { index, item ->
                SegmentedButton(
                    selected = mode == item,
                    onClick = { onModeChange(item) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = SessionConnectorMode.entries.size
                    )
                ) {
                    Text(item.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Surface(
            color = if (diagnostics.hasBase64 || diagnostics.hasCredsJson) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (diagnostics.base64Valid || diagnostics.credsJsonValid) {
                        Icons.Default.CheckCircle
                    } else {
                        Icons.Default.Key
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append(diagnostics.summaryLabel)
                            if (diagnostics.linkedAccountLabel.isNotBlank()) {
                                append(" • ${diagnostics.linkedAccountLabel}")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = mode.hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Connector 1: Defused Base64 SESSION_ID
        OutlinedTextField(
            value = sessionId,
            onValueChange = { if (it.length <= 24_000) onSessionIdChange(it) },
            label = { Text("1) Defused Base64 SESSION_ID (${sessionId.length} chars)") },
            placeholder = { Text("Legacy-MD~eyJub2lzZUtleSI6... (from WhatsApp DM)") },
            singleLine = !showSessionId,
            maxLines = if (showSessionId) 3 else 1,
            visualTransformation = if (showSessionId) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                Row {
                    IconButton(onClick = { showSessionId = !showSessionId }) {
                        Icon(
                            imageVector = if (showSessionId) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showSessionId) "Hide Base64 session" else "Show Base64 session"
                        )
                    }
                    IconButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text.orEmpty().trim()
                            if (pasted.isNotBlank()) {
                                onSessionIdChange(pasted.take(24_000))
                                onNotify("Pasted Defused Base64 SESSION_ID.")
                            } else {
                                onNotify("Clipboard is empty.")
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste Base64 session ID")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("session_base64_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(
                onClick = {
                    if (sessionId.isBlank()) {
                        onNotify("No Defused Base64 SESSION_ID to copy.")
                    } else {
                        clipboard.setText(AnnotatedString(sessionId))
                        onNotify("Copied Defused Base64 SESSION_ID.")
                    }
                }
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Copy Base64")
            }
            TextButton(
                onClick = {
                    SessionCodec.decodeDefusedBase64ToCreds(sessionId)
                        .onSuccess { decoded ->
                            onCredentialsJsonChange(decoded.take(32_000))
                            if (mode == SessionConnectorMode.BASE64) {
                                onModeChange(SessionConnectorMode.BOTH)
                            }
                            onNotify("Decoded Defused Base64 into creds.json.")
                        }
                        .onFailure { err ->
                            onNotify(err.localizedMessage ?: "Could not decode Base64 into JSON.")
                        }
                },
                modifier = Modifier.testTag("decode_base64_to_creds_button")
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Decode -> creds.json")
            }
        }

        // Connector 2: creds.json Credentials File
        OutlinedTextField(
            value = credentialsJson,
            onValueChange = { if (it.length <= 32_000) onCredentialsJsonChange(it) },
            label = { Text("2) creds.json Credentials File (${credentialsJson.length} chars)") },
            placeholder = { Text("Import creds.json or paste JSON object here...") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("session_creds_json_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    importCredsLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("import_creds_json_button")
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import creds.json", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = { exportCredsLauncher.launch("creds.json") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("export_creds_json_button")
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save creds.json", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(
                onClick = {
                    SessionCodec.encodeCredsToDefusedBase64(credentialsJson)
                        .onSuccess { encoded ->
                            onSessionIdChange(encoded.take(24_000))
                            if (mode == SessionConnectorMode.CREDS_FILE) {
                                onModeChange(SessionConnectorMode.BOTH)
                            }
                            onNotify("Encoded creds.json into Defused Base64 SESSION_ID.")
                        }
                        .onFailure { err ->
                            onNotify(err.localizedMessage ?: "Valid JSON required to encode Base64.")
                        }
                },
                modifier = Modifier.testTag("encode_creds_to_base64_button")
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Encode creds.json -> Base64")
            }
        }
    }
}
