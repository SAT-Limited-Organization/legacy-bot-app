package com.example.ui.viewmodels

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BotDeployment
import com.example.data.ConnectionStatus
import com.example.data.ConnectorProbeResult
import com.example.data.DeploymentRepository
import com.example.data.LegacyMdConnectorService
import com.example.data.RepoTelemetry
import com.example.data.SessionCodec
import com.example.data.SessionConnectorMode
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class DeploymentsViewModel(
    private val repository: DeploymentRepository,
    private val connectorService: LegacyMdConnectorService,
    private val currentUserId: String
) : ViewModel() {

    val deploymentsState: StateFlow<UiState<List<BotDeployment>>> =
        repository.observeDeployments(currentUserId)
            .map<List<BotDeployment>, UiState<List<BotDeployment>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing deployments", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load deployments"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private val _repoTelemetry = MutableStateFlow(RepoTelemetry())
    val repoTelemetry: StateFlow<RepoTelemetry> = _repoTelemetry.asStateFlow()

    private val _selectedDeploymentId = MutableStateFlow<String?>(null)
    val selectedDeploymentId: StateFlow<String?> = _selectedDeploymentId.asStateFlow()

    private val _editingDeployment = MutableStateFlow<BotDeployment?>(null)
    val editingDeployment: StateFlow<BotDeployment?> = _editingDeployment.asStateFlow()

    private val _probeInProgress = MutableStateFlow(false)
    val probeInProgress: StateFlow<Boolean> = _probeInProgress.asStateFlow()

    private val _probingDeploymentIds = MutableStateFlow<Set<String>>(emptySet())
    val probingDeploymentIds: StateFlow<Set<String>> = _probingDeploymentIds.asStateFlow()

    private val _lastProbeResult = MutableStateFlow<ConnectorProbeResult?>(null)
    val lastProbeResult: StateFlow<ConnectorProbeResult?> = _lastProbeResult.asStateFlow()

    private val _connectorLogs = MutableStateFlow<List<ConnectorProbeResult>>(emptyList())
    val connectorLogs: StateFlow<List<ConnectorProbeResult>> = _connectorLogs.asStateFlow()

    private val _qrImageBytes = MutableStateFlow<ByteArray?>(null)
    val qrImageBytes: StateFlow<ByteArray?> = _qrImageBytes.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    init {
        refreshRepoTelemetry()
    }

    fun refreshRepoTelemetry() {
        viewModelScope.launch {
            connectorService.fetchRepoTelemetry().onSuccess { telemetry ->
                _repoTelemetry.value = telemetry
            }
        }
    }

    fun selectDeployment(deploymentId: String?) {
        _selectedDeploymentId.value = deploymentId
    }

    fun startEditing(deployment: BotDeployment?) {
        _editingDeployment.value = deployment
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun saveDeployment(draft: BotDeployment, onSaved: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            try {
                if (draft.id.isBlank()) {
                    val result = repository.createDeployment(draft)
                    result.onSuccess { newId ->
                        _selectedDeploymentId.value = newId
                        _editingDeployment.value = null
                        _feedbackMessage.value = "Saved '${draft.name}' to cloud workspace."
                        onSaved(newId)
                    }.onFailure { err ->
                        _feedbackMessage.value = err.localizedMessage ?: "Failed to save deployment."
                    }
                } else {
                    val result = repository.updateDeploymentConfig(draft)
                    result.onSuccess {
                        _selectedDeploymentId.value = draft.id
                        _editingDeployment.value = null
                        _feedbackMessage.value = "Updated '${draft.name}'."
                        onSaved(draft.id)
                    }.onFailure { err ->
                        _feedbackMessage.value = err.localizedMessage ?: "Failed to update deployment."
                    }
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun deleteDeployment(deploymentId: String) {
        viewModelScope.launch {
            val result = repository.deleteDeployment(deploymentId)
            result.onSuccess {
                if (_selectedDeploymentId.value == deploymentId) {
                    _selectedDeploymentId.value = null
                }
                _feedbackMessage.value = "Deployment deleted."
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "Delete failed."
            }
        }
    }

    fun probeEndpoint(
        deploymentId: String?,
        endpointUrl: String,
        path: String
    ) {
        if (endpointUrl.isBlank()) {
            _feedbackMessage.value = "Enter a bot server URL to probe."
            return
        }
        viewModelScope.launch {
            _probeInProgress.value = true
            if (!deploymentId.isNullOrBlank()) {
                _probingDeploymentIds.value = _probingDeploymentIds.value + deploymentId
            }
            try {
                val res = connectorService.probeEndpoint(endpointUrl, path)
                recordProbeResult(res)
                if (!deploymentId.isNullOrBlank()) {
                    val status = when {
                        res.success -> ConnectionStatus.CONNECTED
                        res.statusCode > 0 -> ConnectionStatus.ERROR
                        else -> ConnectionStatus.OFFLINE
                    }
                    val msg = if (res.statusCode > 0) {
                        "HTTP ${res.statusCode} (${res.latencyMs}ms)"
                    } else {
                        res.bodySnippet.take(120)
                    }
                    repository.updateConnectorTelemetry(
                        deploymentId = deploymentId,
                        endpointUrl = endpointUrl,
                        status = status,
                        latencyMs = res.latencyMs,
                        message = msg
                    )
                }
            } finally {
                if (!deploymentId.isNullOrBlank()) {
                    _probingDeploymentIds.value = _probingDeploymentIds.value - deploymentId
                }
                _probeInProgress.value = _probingDeploymentIds.value.isNotEmpty()
            }
        }
    }

    fun probeAllEndpoints() {
        val currentList = (deploymentsState.value as? UiState.Success)?.data.orEmpty()
        val targets = currentList.filter { it.endpointUrl.isNotBlank() }
        if (targets.isEmpty()) {
            _feedbackMessage.value = "Add an endpoint URL to at least one bot node to run a health check."
            return
        }
        viewModelScope.launch {
            _probeInProgress.value = true
            _probingDeploymentIds.value = _probingDeploymentIds.value + targets.map { it.id }
            try {
                val outcomes = coroutineScope {
                    targets.map { dep ->
                        async {
                            val res = connectorService.probeEndpoint(dep.endpointUrl, "/")
                            recordProbeResult(res)
                            val status = when {
                                res.success -> ConnectionStatus.CONNECTED
                                res.statusCode > 0 -> ConnectionStatus.ERROR
                                else -> ConnectionStatus.OFFLINE
                            }
                            val msg = if (res.statusCode > 0) {
                                "HTTP ${res.statusCode} (${res.latencyMs}ms)"
                            } else {
                                res.bodySnippet.take(120)
                            }
                            repository.updateConnectorTelemetry(
                                deploymentId = dep.id,
                                endpointUrl = dep.endpointUrl,
                                status = status,
                                latencyMs = res.latencyMs,
                                message = msg
                            )
                            res.success
                        }
                    }.awaitAll()
                }
                val reachable = outcomes.count { it }
                _feedbackMessage.value = "Fleet check complete: $reachable/${targets.size} endpoints reachable."
            } finally {
                _probingDeploymentIds.value = _probingDeploymentIds.value - targets.map { it.id }.toSet()
                _probeInProgress.value = _probingDeploymentIds.value.isNotEmpty()
            }
        }
    }

    fun quickUpdateEndpoint(
        deployment: BotDeployment,
        newUrl: String,
        newStatus: ConnectionStatus,
        probeAfterSave: Boolean
    ) {
        val trimmedUrl = newUrl.trim()
        val resolvedStatus = if (trimmedUrl.isBlank() && newStatus == ConnectionStatus.CONNECTED) {
            ConnectionStatus.OFFLINE
        } else {
            newStatus
        }
        val msg = if (trimmedUrl.isBlank()) "Endpoint URL cleared" else "Endpoint URL updated"
        viewModelScope.launch {
            _isSaving.value = true
            try {
                repository.updateConnectorTelemetry(
                    deploymentId = deployment.id,
                    endpointUrl = trimmedUrl,
                    status = resolvedStatus,
                    latencyMs = deployment.lastLatencyMs,
                    message = msg
                ).onSuccess {
                    if (probeAfterSave && trimmedUrl.isNotBlank()) {
                        probeEndpoint(deployment.id, trimmedUrl, "/")
                    } else {
                        _feedbackMessage.value = "Saved endpoint for '${deployment.name}'."
                    }
                }.onFailure { err ->
                    _feedbackMessage.value = err.localizedMessage ?: "Failed to update endpoint."
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun requestPairingCode(
        deploymentId: String?,
        endpointUrl: String,
        pairingPath: String,
        phoneNumber: String
    ) {
        if (endpointUrl.isBlank()) {
            _feedbackMessage.value = "Enter your Legacy-MD server URL first."
            return
        }
        if (phoneNumber.filter { it.isDigit() }.length < 7) {
            _feedbackMessage.value = "Enter a full WhatsApp number with country code."
            return
        }
        viewModelScope.launch {
            _probeInProgress.value = true
            try {
                val res = connectorService.requestPairingCode(endpointUrl, pairingPath, phoneNumber)
                recordProbeResult(res)
                if (!deploymentId.isNullOrBlank()) {
                    val status = when {
                        res.extractedPairingCode != null -> ConnectionStatus.PAIRING
                        res.success -> ConnectionStatus.CONNECTED
                        res.statusCode > 0 -> ConnectionStatus.ERROR
                        else -> ConnectionStatus.OFFLINE
                    }
                    val msg = res.extractedPairingCode?.let { "Pairing code: $it" }
                        ?: if (res.statusCode > 0) "Pairing HTTP ${res.statusCode}" else res.bodySnippet.take(120)
                    repository.updateConnectorTelemetry(
                        deploymentId = deploymentId,
                        endpointUrl = endpointUrl,
                        status = status,
                        latencyMs = res.latencyMs,
                        message = msg
                    )
                }
            } finally {
                _probeInProgress.value = false
            }
        }
    }

    fun fetchQrCode(
        deploymentId: String?,
        endpointUrl: String,
        qrPath: String
    ) {
        if (endpointUrl.isBlank()) {
            _feedbackMessage.value = "Enter your Legacy-MD pair server URL first."
            return
        }
        viewModelScope.launch {
            _probeInProgress.value = true
            _qrImageBytes.value = null
            try {
                val (res, bytes) = connectorService.fetchQrCode(endpointUrl, qrPath)
                recordProbeResult(res)
                _qrImageBytes.value = bytes
                if (bytes == null && res.success) {
                    _feedbackMessage.value = "Page loaded; tap Open Portal if QR is rendered via WebSocket."
                }
                if (!deploymentId.isNullOrBlank()) {
                    val status = when {
                        bytes != null -> ConnectionStatus.PAIRING
                        res.success -> ConnectionStatus.CONNECTED
                        res.statusCode > 0 -> ConnectionStatus.ERROR
                        else -> ConnectionStatus.OFFLINE
                    }
                    val msg = if (bytes != null) "QR ready (${res.latencyMs}ms)" else "QR probe HTTP ${res.statusCode}"
                    repository.updateConnectorTelemetry(
                        deploymentId = deploymentId,
                        endpointUrl = endpointUrl,
                        status = status,
                        latencyMs = res.latencyMs,
                        message = msg
                    )
                }
            } finally {
                _probeInProgress.value = false
            }
        }
    }

    fun saveSessionConnectors(
        deploymentId: String?,
        mode: SessionConnectorMode,
        sessionId: String,
        credentialsJson: String
    ) {
        if (sessionId.isBlank() && credentialsJson.isBlank()) {
            _feedbackMessage.value = "Paste a Defused Base64 SESSION_ID or import creds.json first."
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val diag = SessionCodec.diagnose(sessionId, credentialsJson)
                val status = if (diag.hasBase64 || diag.hasCredsJson) {
                    ConnectionStatus.PAIRING
                } else {
                    ConnectionStatus.OFFLINE
                }
                val summary = if (diag.linkedAccountLabel.isNotBlank()) {
                    "${diag.summaryLabel} (${diag.linkedAccountLabel})"
                } else {
                    diag.summaryLabel
                }

                if (deploymentId.isNullOrBlank()) {
                    val created = BotDeployment(
                        name = "Legacy-MD Session Node",
                        sessionConnectorMode = mode.name,
                        sessionId = sessionId.trim(),
                        credentialsJson = credentialsJson.trim(),
                        connectionStatus = status.name,
                        lastPingMessage = summary
                    )
                    repository.createDeployment(created)
                        .onSuccess { newId ->
                            _selectedDeploymentId.value = newId
                            _feedbackMessage.value = "Created cloud deployment with $summary."
                        }
                        .onFailure { err ->
                            _feedbackMessage.value = err.localizedMessage ?: "Failed to save session connectors."
                        }
                } else {
                    repository.updateSessionConnectors(
                        deploymentId = deploymentId,
                        sessionConnectorMode = mode,
                        sessionId = sessionId,
                        credentialsJson = credentialsJson,
                        status = status,
                        message = summary
                    ).onSuccess {
                        _feedbackMessage.value = "Saved session connectors ($summary)."
                    }.onFailure { err ->
                        _feedbackMessage.value = err.localizedMessage ?: "Failed to update session connectors."
                    }
                }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun pushSessionToBot(
        deploymentId: String?,
        endpointUrl: String,
        sessionPath: String,
        mode: SessionConnectorMode,
        sessionId: String,
        credentialsJson: String
    ) {
        if (endpointUrl.isBlank()) {
            _feedbackMessage.value = "Enter your deployed Legacy-MD server URL first."
            return
        }
        if (sessionId.isBlank() && credentialsJson.isBlank()) {
            _feedbackMessage.value = "Add a Defused Base64 SESSION_ID or creds.json before pushing."
            return
        }
        viewModelScope.launch {
            _probeInProgress.value = true
            try {
                val res = connectorService.pushSessionToBot(
                    baseUrl = endpointUrl,
                    path = sessionPath,
                    mode = mode,
                    sessionId = sessionId,
                    credentialsJson = credentialsJson
                )
                recordProbeResult(res)
                if (!deploymentId.isNullOrBlank()) {
                    val status = if (res.success) ConnectionStatus.CONNECTED else ConnectionStatus.ERROR
                    val msg = if (res.success) {
                        "Session pushed (${mode.shortLabel}) • HTTP ${res.statusCode}"
                    } else if (res.statusCode > 0) {
                        "Session push HTTP ${res.statusCode}"
                    } else {
                        res.bodySnippet.take(120)
                    }
                    repository.updateConnectorTelemetry(
                        deploymentId = deploymentId,
                        endpointUrl = endpointUrl,
                        status = status,
                        latencyMs = res.latencyMs,
                        message = msg
                    )
                }
            } finally {
                _probeInProgress.value = false
            }
        }
    }

    fun dispatchWebhook(
        endpointUrl: String,
        path: String,
        method: String,
        jsonBody: String
    ) {
        if (endpointUrl.isBlank()) {
            _feedbackMessage.value = "Enter your Legacy-MD server URL first."
            return
        }
        viewModelScope.launch {
            _probeInProgress.value = true
            try {
                val res = connectorService.dispatchWebhook(endpointUrl, path, method, jsonBody)
                recordProbeResult(res)
            } finally {
                _probeInProgress.value = false
            }
        }
    }

    private fun recordProbeResult(res: ConnectorProbeResult) {
        _lastProbeResult.value = res
        _connectorLogs.value = (listOf(res) + _connectorLogs.value).take(25)
    }

    private companion object {
        const val TAG = "DeploymentsVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
