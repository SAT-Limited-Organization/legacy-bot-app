package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ConnectionStatus
import com.example.data.DeploymentRepository
import com.example.data.LegacyMdConnectorService
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.configureAppCheck
import com.example.firebase.signOutUser
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ConnectorScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DeployWizardScreen
import com.example.ui.screens.GeminiChatScreen
import com.example.ui.theme.LegacyMdTheme
import com.example.ui.viewmodels.DeploymentsViewModel
import com.example.ui.viewmodels.GeminiBotViewModel
import com.example.ui.viewmodels.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_DEPLOY = "deploy"
const val ROUTE_CONNECTOR = "connector"
const val ROUTE_ASSISTANT = "assistant"

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
    val tag: String
)

private val NAV_TABS = listOf(
    NavTab(ROUTE_DASHBOARD, R.string.nav_dashboard, Icons.Default.Dns, "nav_dashboard"),
    NavTab(ROUTE_DEPLOY, R.string.nav_deploy, Icons.Default.CloudUpload, "nav_deploy"),
    NavTab(ROUTE_CONNECTOR, R.string.nav_connector, Icons.Default.Hub, "nav_connector"),
    NavTab(ROUTE_ASSISTANT, R.string.nav_assistant, Icons.Default.AutoAwesome, "nav_assistant")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            LegacyMdTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedShell(
                currentUserId = uid,
                userEmail = user.email.orEmpty(),
                onSignOut = {
                    signOutUser(
                        credentialManager = credentialManager,
                        scope = scope
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(
    currentUserId: String,
    userEmail: String,
    onSignOut: () -> Unit
) {
    val deploymentsViewModel: DeploymentsViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                DeploymentsViewModel(
                    repository = DeploymentRepository(db),
                    connectorService = LegacyMdConnectorService(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val geminiViewModel: GeminiBotViewModel = viewModel(key = "gemini_$currentUserId")

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val deploymentsState by deploymentsViewModel.deploymentsState.collectAsStateWithLifecycle()
    val repoTelemetry by deploymentsViewModel.repoTelemetry.collectAsStateWithLifecycle()
    val selectedDeploymentId by deploymentsViewModel.selectedDeploymentId.collectAsStateWithLifecycle()
    val editingDeployment by deploymentsViewModel.editingDeployment.collectAsStateWithLifecycle()
    val probeInProgress by deploymentsViewModel.probeInProgress.collectAsStateWithLifecycle()
    val probingDeploymentIds by deploymentsViewModel.probingDeploymentIds.collectAsStateWithLifecycle()
    val lastProbeResult by deploymentsViewModel.lastProbeResult.collectAsStateWithLifecycle()
    val qrImageBytes by deploymentsViewModel.qrImageBytes.collectAsStateWithLifecycle()
    val connectorLogs by deploymentsViewModel.connectorLogs.collectAsStateWithLifecycle()
    val feedbackMessage by deploymentsViewModel.feedbackMessage.collectAsStateWithLifecycle()
    val isSaving by deploymentsViewModel.isSaving.collectAsStateWithLifecycle()

    val chatMessages by geminiViewModel.messages.collectAsStateWithLifecycle()
    val isGenerating by geminiViewModel.isGenerating.collectAsStateWithLifecycle()
    val chatError by geminiViewModel.errorMessage.collectAsStateWithLifecycle()
    val selectedRole by geminiViewModel.selectedRole.collectAsStateWithLifecycle()
    val fastMode by geminiViewModel.fastMode.collectAsStateWithLifecycle()
    val attachContext by geminiViewModel.attachDeploymentContext.collectAsStateWithLifecycle()

    val deploymentsList = (deploymentsState as? UiState.Success)?.data.orEmpty()
    val activeDeployment = deploymentsList.firstOrNull { it.id == selectedDeploymentId }
        ?: deploymentsList.firstOrNull()

    LaunchedEffect(feedbackMessage) {
        val msg = feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            deploymentsViewModel.clearFeedback()
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        if (userEmail.isNotBlank()) {
                            Text(
                                text = userEmail.substringBefore("@"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = stringResource(R.string.sign_out)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NAV_TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(tab.icon, contentDescription = stringResource(tab.labelRes))
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        NAV_TABS.forEach { tab ->
                            NavigationRailItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(tab.icon, contentDescription = stringResource(tab.labelRes))
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                deploymentsState = deploymentsState,
                                repoTelemetry = repoTelemetry,
                                probeInProgress = probeInProgress,
                                probingDeploymentIds = probingDeploymentIds,
                                onRefreshRepo = { deploymentsViewModel.refreshRepoTelemetry() },
                                onCreateNew = {
                                    deploymentsViewModel.startEditing(null)
                                    navigateToTab(ROUTE_DEPLOY)
                                },
                                onEditDeployment = { dep ->
                                    deploymentsViewModel.startEditing(dep)
                                    navigateToTab(ROUTE_DEPLOY)
                                },
                                onOpenConnector = { dep ->
                                    deploymentsViewModel.selectDeployment(dep.id)
                                    navigateToTab(ROUTE_CONNECTOR)
                                },
                                onQuickProbe = { dep ->
                                    deploymentsViewModel.probeEndpoint(dep.id, dep.endpointUrl, "/")
                                },
                                onPingAllEndpoints = {
                                    deploymentsViewModel.probeAllEndpoints()
                                },
                                onQuickUpdateEndpoint = { dep, newUrl, newStatus, probeAfter ->
                                    deploymentsViewModel.quickUpdateEndpoint(dep, newUrl, newStatus, probeAfter)
                                },
                                onDeleteDeployment = { depId ->
                                    deploymentsViewModel.deleteDeployment(depId)
                                },
                                onNotify = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(ROUTE_DEPLOY) {
                            DeployWizardScreen(
                                editingDeployment = editingDeployment,
                                isSaving = isSaving,
                                onSaveDeployment = { draft ->
                                    deploymentsViewModel.saveDeployment(draft) {
                                        navigateToTab(ROUTE_DASHBOARD)
                                    }
                                },
                                onClearEditing = { deploymentsViewModel.startEditing(null) },
                                onNotify = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(ROUTE_CONNECTOR) {
                            ConnectorScreen(
                                deployments = deploymentsList,
                                selectedDeploymentId = selectedDeploymentId,
                                probeInProgress = probeInProgress,
                                isSaving = isSaving,
                                lastProbeResult = lastProbeResult,
                                qrImageBytes = qrImageBytes,
                                connectorLogs = connectorLogs,
                                onSelectDeployment = { deploymentsViewModel.selectDeployment(it) },
                                onProbeEndpoint = { depId, url, path ->
                                    deploymentsViewModel.probeEndpoint(depId, url, path)
                                },
                                onSaveEndpointUrl = { dep, newUrl ->
                                    deploymentsViewModel.quickUpdateEndpoint(
                                        deployment = dep,
                                        newUrl = newUrl,
                                        newStatus = ConnectionStatus.fromRaw(dep.connectionStatus),
                                        probeAfterSave = false
                                    )
                                },
                                onRequestPairingCode = { depId, url, pairPath, phone ->
                                    deploymentsViewModel.requestPairingCode(depId, url, pairPath, phone)
                                },
                                onFetchQrCode = { depId, url, qrPath ->
                                    deploymentsViewModel.fetchQrCode(depId, url, qrPath)
                                },
                                onSaveSessionConnectors = { depId, mode, sessId, credsJson ->
                                    deploymentsViewModel.saveSessionConnectors(depId, mode, sessId, credsJson)
                                },
                                onPushSessionToBot = { depId, url, sessionPath, mode, sessId, credsJson ->
                                    deploymentsViewModel.pushSessionToBot(
                                        depId,
                                        url,
                                        sessionPath,
                                        mode,
                                        sessId,
                                        credsJson
                                    )
                                },
                                onDispatchWebhook = { url, path, method, body ->
                                    deploymentsViewModel.dispatchWebhook(url, path, method, body)
                                },
                                onNotify = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable(ROUTE_ASSISTANT) {
                            GeminiChatScreen(
                                messages = chatMessages,
                                isGenerating = isGenerating,
                                errorMessage = chatError,
                                selectedRole = selectedRole,
                                fastMode = fastMode,
                                attachContext = attachContext,
                                activeDeployment = activeDeployment,
                                onSelectRole = { geminiViewModel.selectRole(it) },
                                onToggleFastMode = { geminiViewModel.toggleFastMode() },
                                onToggleAttachContext = { geminiViewModel.toggleAttachContext() },
                                onClearChat = { geminiViewModel.clearChat() },
                                onDismissError = { geminiViewModel.dismissError() },
                                onSendMessage = { text ->
                                    geminiViewModel.sendMessage(text, activeDeployment)
                                },
                                onNotify = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
