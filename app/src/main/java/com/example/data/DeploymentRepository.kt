package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class DeploymentRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeDeployments(userId: String): Flow<List<BotDeployment>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/deployments"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("deployments")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BotDeployment::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createDeployment(deployment: BotDeployment): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/deployments"
        return try {
            val uid = requireUserId()
            val sanitized = sanitizeForRules(deployment, uid)
            val docRef = db.collection("users").document(uid).collection("deployments").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to sanitized.name,
                "platform" to sanitized.platform,
                "endpointUrl" to sanitized.endpointUrl,
                "ownerNumber" to sanitized.ownerNumber,
                "prefix" to sanitized.prefix,
                "botMode" to sanitized.botMode,
                "sessionConnectorMode" to sanitized.sessionConnectorMode,
                "sessionId" to sanitized.sessionId,
                "credentialsJson" to sanitized.credentialsJson,
                "autoRead" to sanitized.autoRead,
                "autoStatusView" to sanitized.autoStatusView,
                "alwaysOnline" to sanitized.alwaysOnline,
                "antiDelete" to sanitized.antiDelete,
                "databaseUrl" to sanitized.databaseUrl,
                "connectionStatus" to sanitized.connectionStatus,
                "lastLatencyMs" to sanitized.lastLatencyMs,
                "lastPingMessage" to sanitized.lastPingMessage,
                "notes" to sanitized.notes,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDeploymentConfig(deployment: BotDeployment): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/deployments/${deployment.id}"
        return try {
            val uid = requireUserId()
            require(deployment.id.isNotBlank()) { "Deployment ID must not be blank for update." }
            val sanitized = sanitizeForRules(deployment, uid)
            val docRef = db.collection("users")
                .document(uid)
                .collection("deployments")
                .document(deployment.id)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to sanitized.name,
                    "platform" to sanitized.platform,
                    "endpointUrl" to sanitized.endpointUrl,
                    "ownerNumber" to sanitized.ownerNumber,
                    "prefix" to sanitized.prefix,
                    "botMode" to sanitized.botMode,
                    "sessionConnectorMode" to sanitized.sessionConnectorMode,
                    "sessionId" to sanitized.sessionId,
                    "credentialsJson" to sanitized.credentialsJson,
                    "autoRead" to sanitized.autoRead,
                    "autoStatusView" to sanitized.autoStatusView,
                    "alwaysOnline" to sanitized.alwaysOnline,
                    "antiDelete" to sanitized.antiDelete,
                    "databaseUrl" to sanitized.databaseUrl,
                    "connectionStatus" to sanitized.connectionStatus,
                    "notes" to sanitized.notes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateSessionConnectors(
        deploymentId: String,
        sessionConnectorMode: SessionConnectorMode,
        sessionId: String,
        credentialsJson: String,
        status: ConnectionStatus,
        message: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/deployments/$deploymentId"
        return try {
            val uid = requireUserId()
            require(deploymentId.isNotBlank()) { "Deployment ID must not be blank." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("deployments")
                .document(deploymentId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "sessionConnectorMode" to sessionConnectorMode.name,
                    "sessionId" to sessionId.trim().take(24_000),
                    "credentialsJson" to credentialsJson.trim().take(32_000),
                    "connectionStatus" to status.name,
                    "lastPingMessage" to message.trim().ifBlank { "Session connectors updated" }.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateConnectorTelemetry(
        deploymentId: String,
        endpointUrl: String,
        status: ConnectionStatus,
        latencyMs: Long,
        message: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/deployments/$deploymentId"
        return try {
            val uid = requireUserId()
            require(deploymentId.isNotBlank()) { "Deployment ID must not be blank." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("deployments")
                .document(deploymentId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "endpointUrl" to endpointUrl.trim().take(300),
                    "connectionStatus" to status.name,
                    "lastLatencyMs" to latencyMs.coerceIn(0L, 120_000L),
                    "lastPingMessage" to message.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDeployment(deploymentId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/deployments/$deploymentId"
        return try {
            val uid = requireUserId()
            require(deploymentId.isNotBlank()) { "Deployment ID must not be blank." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("deployments")
                .document(deploymentId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun sanitizeForRules(input: BotDeployment, uid: String): BotDeployment {
        val validName = input.name.trim().ifBlank { "Legacy-MD Node" }.take(60)
        val validPlatform = HostingPlatform.fromRaw(input.platform).name
        val validPrefix = input.prefix.trim().ifBlank { "." }.take(5)
        val validMode = if (input.botMode == "private") "private" else "public"
        val validConnectorMode = SessionConnectorMode.fromRaw(input.sessionConnectorMode).name
        val validStatus = ConnectionStatus.fromRaw(input.connectionStatus).name
        return input.copy(
            userId = uid,
            name = validName,
            platform = validPlatform,
            endpointUrl = input.endpointUrl.trim().take(300),
            ownerNumber = input.ownerNumber.trim().take(30),
            prefix = validPrefix,
            botMode = validMode,
            sessionConnectorMode = validConnectorMode,
            sessionId = input.sessionId.trim().take(24_000),
            credentialsJson = input.credentialsJson.trim().take(32_000),
            databaseUrl = input.databaseUrl.trim().take(300),
            connectionStatus = validStatus,
            lastLatencyMs = input.lastLatencyMs.coerceIn(0L, 120_000L),
            lastPingMessage = input.lastPingMessage.trim().ifBlank { "Not tested yet" }.take(300),
            notes = input.notes.trim().take(500)
        )
    }
}
