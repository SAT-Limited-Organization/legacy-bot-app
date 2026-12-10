package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class HostingPlatform(
    val displayName: String,
    val badge: String,
    val deployUrl: String,
    val summary: String
) {
    RENDER(
        displayName = "Render",
        badge = "PaaS",
        deployUrl = "https://dashboard.render.com/select-repo?type=web",
        summary = "Auto-deploy Node.js web service from GitHub with health-check endpoint."
    ),
    KOYEB(
        displayName = "Koyeb",
        badge = "Edge",
        deployUrl = "https://app.koyeb.com/deploy?type=git&repository=github.com/SAT-Limited-Organization/Legacy-MD",
        summary = "Fast Docker or Buildpack deployment with persistent HTTP health probe."
    ),
    RAILWAY(
        displayName = "Railway",
        badge = "Cloud",
        deployUrl = "https://railway.app/new/template",
        summary = "Managed Node.js container with instant env var sync and restart policy."
    ),
    HEROKU(
        displayName = "Heroku",
        badge = "Dyno",
        deployUrl = "https://heroku.com/deploy?template=https://github.com/SAT-Limited-Organization/Legacy-MD",
        summary = "Classic app.json Heroku dyno deployment for Legacy-MD."
    ),
    VPS_DOCKER(
        displayName = "VPS / Docker",
        badge = "Self-Host",
        deployUrl = "https://github.com/SAT-Limited-Organization/Legacy-MD",
        summary = "Ubuntu / Debian VPS with Docker Compose or PM2 process supervision."
    ),
    TERMUX(
        displayName = "Termux / Local",
        badge = "Local",
        deployUrl = "https://github.com/SAT-Limited-Organization/Legacy-MD",
        summary = "Run directly on Android Termux or local Node.js workstation."
    );

    companion object {
        fun fromRaw(raw: String): HostingPlatform =
            entries.firstOrNull { it.name == raw } ?: RENDER
    }
}

enum class SessionConnectorMode(
    val label: String,
    val shortLabel: String,
    val hint: String
) {
    BASE64(
        label = "Defused Base64",
        shortLabel = "Base64",
        hint = "Connects bot code to WhatsApp using SESSION_ID in .env / platform env vars."
    ),
    CREDS_FILE(
        label = "creds.json File",
        shortLabel = "creds.json",
        hint = "Connects bot code to WhatsApp by writing session/creds.json into auth storage."
    ),
    BOTH(
        label = "Both (Dual)",
        shortLabel = "Dual",
        hint = "Arms both defused Base64 SESSION_ID and session/creds.json for redundant failover."
    );

    companion object {
        fun fromRaw(raw: String): SessionConnectorMode =
            entries.firstOrNull { it.name == raw } ?: BASE64
    }
}

enum class ConnectionStatus(val label: String) {
    CONNECTED("Connected"),
    PAIRING("Pairing"),
    DEPLOYING("Deploying"),
    OFFLINE("Offline"),
    ERROR("Error");

    companion object {
        fun fromRaw(raw: String): ConnectionStatus =
            entries.firstOrNull { it.name == raw } ?: OFFLINE
    }
}

@Keep
@IgnoreExtraProperties
data class BotDeployment(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "Legacy-MD Node",
    val platform: String = HostingPlatform.RENDER.name,
    val endpointUrl: String = "",
    val ownerNumber: String = "",
    val prefix: String = ".",
    val botMode: String = "public",
    val sessionConnectorMode: String = SessionConnectorMode.BASE64.name,
    val sessionId: String = "",
    val credentialsJson: String = "",
    val autoRead: Boolean = false,
    val autoStatusView: Boolean = true,
    val alwaysOnline: Boolean = true,
    val antiDelete: Boolean = false,
    val databaseUrl: String = "",
    val connectionStatus: String = ConnectionStatus.OFFLINE.name,
    val lastLatencyMs: Long = 0L,
    val lastPingMessage: String = "Not tested yet",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class RepoTelemetry(
    val fullName: String = "SAT-Limited-Organization/Legacy-MD",
    val description: String = "Multi-device WhatsApp bot built with Baileys",
    val stars: Int = 0,
    val forks: Int = 0,
    val openIssues: Int = 0,
    val defaultBranch: String = "main",
    val language: String = "JavaScript",
    val pushedAt: String = "",
    val htmlUrl: String = "https://github.com/SAT-Limited-Organization/Legacy-MD",
    val isLiveFetched: Boolean = false
)

data class ConnectorProbeResult(
    val success: Boolean,
    val statusCode: Int,
    val latencyMs: Long,
    val urlTested: String,
    val bodySnippet: String,
    val extractedPairingCode: String? = null,
    val timestampLabel: String
)

object DeploymentArtifactGenerator {
    const val REPO_GIT_URL = "https://github.com/SAT-Limited-Organization/Legacy-MD.git"
    const val OFFICIAL_PAIR_SITE_URL = "https://legacy-bot-pair-code.onrender.com/"

    private fun resolveEffectiveSessionId(deployment: BotDeployment): String {
        val raw = deployment.sessionId.trim()
        if (raw.isNotBlank()) return raw
        val mode = SessionConnectorMode.fromRaw(deployment.sessionConnectorMode)
        if (mode != SessionConnectorMode.CREDS_FILE && deployment.credentialsJson.isNotBlank()) {
            SessionCodec.encodeCredsToDefusedBase64(deployment.credentialsJson)
                .getOrNull()
                ?.let { return it }
        }
        return ""
    }

    private fun resolveEffectiveCredsJson(deployment: BotDeployment): String? {
        val raw = deployment.credentialsJson.trim()
        if (raw.isNotBlank()) return raw
        if (deployment.sessionId.isNotBlank()) {
            return SessionCodec.decodeDefusedBase64ToCreds(deployment.sessionId).getOrNull()
        }
        return null
    }

    fun generateCredsJson(deployment: BotDeployment): String {
        return resolveEffectiveCredsJson(deployment)
            ?: """
                {
                  "_notice": "Import or paste your creds.json file from WhatsApp DM, or decode a Defused Base64 SESSION_ID."
                }
            """.trimIndent()
    }

    fun generateEnvFile(deployment: BotDeployment): String = buildString {
        val mode = SessionConnectorMode.fromRaw(deployment.sessionConnectorMode)
        val effectiveSessionId = resolveEffectiveSessionId(deployment)

        appendLine("# Generated by Legacy MD Control Plane")
        appendLine("# Target Repository: $REPO_GIT_URL")
        appendLine("# Session Connector Mode: ${mode.label}")
        appendLine("BOT_NAME=${deployment.name.ifBlank { "Legacy-MD" }}")
        appendLine("OWNER_NUMBER=${deployment.ownerNumber.ifBlank { "263700000000" }}")
        appendLine("PREFIX=${deployment.prefix.ifBlank { "." }}")
        appendLine("MODE=${deployment.botMode.ifBlank { "public" }}")
        if (mode == SessionConnectorMode.CREDS_FILE && effectiveSessionId.isBlank()) {
            appendLine("# Auth via mounted session/creds.json credentials file")
            appendLine("SESSION_ID=")
        } else {
            appendLine("SESSION_ID=${effectiveSessionId.ifBlank { "PASTE_YOUR_DEFUSED_BASE64_SESSION_ID" }}")
        }
        appendLine("AUTO_READ=${deployment.autoRead}")
        appendLine("AUTO_STATUS_VIEW=${deployment.autoStatusView}")
        appendLine("ALWAYS_ONLINE=${deployment.alwaysOnline}")
        appendLine("ANTI_DELETE=${deployment.antiDelete}")
        if (deployment.databaseUrl.isNotBlank()) {
            appendLine("DATABASE_URL=${deployment.databaseUrl}")
        }
        appendLine("PORT=3000")
    }.trimEnd()

    fun generateDockerCompose(deployment: BotDeployment): String = buildString {
        val mode = SessionConnectorMode.fromRaw(deployment.sessionConnectorMode)
        val effectiveSessionId = resolveEffectiveSessionId(deployment)
        val includeVolume = mode == SessionConnectorMode.CREDS_FILE ||
            mode == SessionConnectorMode.BOTH ||
            deployment.credentialsJson.isNotBlank()

        appendLine("services:")
        appendLine("  legacy-md:")
        appendLine("    image: node:20-alpine")
        appendLine("    container_name: ${deployment.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "legacy-md" }}")
        appendLine("    working_dir: /app")
        appendLine("    restart: unless-stopped")
        appendLine("    ports:")
        appendLine("      - \"3000:3000\"")
        if (includeVolume) {
            appendLine("    volumes:")
            appendLine("      - ./session:/app/session")
            appendLine("      - ./sessions:/app/sessions")
        }
        appendLine("    environment:")
        appendLine("      BOT_NAME: \"${deployment.name.ifBlank { "Legacy-MD" }}\"")
        appendLine("      OWNER_NUMBER: \"${deployment.ownerNumber}\"")
        appendLine("      PREFIX: \"${deployment.prefix.ifBlank { "." }}\"")
        appendLine("      MODE: \"${deployment.botMode}\"")
        appendLine("      SESSION_ID: \"$effectiveSessionId\"")
        appendLine("      AUTO_READ: \"${deployment.autoRead}\"")
        appendLine("      AUTO_STATUS_VIEW: \"${deployment.autoStatusView}\"")
        appendLine("      ALWAYS_ONLINE: \"${deployment.alwaysOnline}\"")
        appendLine("      ANTI_DELETE: \"${deployment.antiDelete}\"")
        appendLine("    command: sh -c \"git clone $REPO_GIT_URL . || git pull; npm install && npm start\"")
    }.trimEnd()

    fun generateShellDeployScript(deployment: BotDeployment): String {
        val platform = HostingPlatform.fromRaw(deployment.platform)
        val mode = SessionConnectorMode.fromRaw(deployment.sessionConnectorMode)
        val credsPayload = if (mode != SessionConnectorMode.BASE64 || deployment.credentialsJson.isNotBlank()) {
            resolveEffectiveCredsJson(deployment)
        } else {
            null
        }

        return when (platform) {
            HostingPlatform.TERMUX -> buildString {
                appendLine("#!/data/data/com.termux/files/usr/bin/bash")
                appendLine("pkg update -y && pkg install -y git nodejs-lts ffmpeg")
                appendLine("git clone $REPO_GIT_URL Legacy-MD")
                appendLine("cd Legacy-MD || exit 1")
                appendLine("cat <<'EOF' > .env")
                appendLine(generateEnvFile(deployment))
                appendLine("EOF")
                if (!credsPayload.isNullOrBlank()) {
                    appendLine("mkdir -p session sessions")
                    appendLine("cat <<'LEGACY_CREDS_EOF' > session/creds.json")
                    appendLine(credsPayload)
                    appendLine("LEGACY_CREDS_EOF")
                    appendLine("cp session/creds.json sessions/creds.json")
                }
                appendLine("npm install && npm start")
            }.trimEnd()

            else -> buildString {
                appendLine("#!/usr/bin/env bash")
                appendLine("set -e")
                appendLine("git clone $REPO_GIT_URL Legacy-MD")
                appendLine("cd Legacy-MD")
                appendLine("cat <<'EOF' > .env")
                appendLine(generateEnvFile(deployment))
                appendLine("EOF")
                if (!credsPayload.isNullOrBlank()) {
                    appendLine("mkdir -p session sessions")
                    appendLine("cat <<'LEGACY_CREDS_EOF' > session/creds.json")
                    appendLine(credsPayload)
                    appendLine("LEGACY_CREDS_EOF")
                    appendLine("cp session/creds.json sessions/creds.json")
                }
                appendLine("npm ci --omit=dev || npm install")
                appendLine("npx pm2 start index.js --name \"${deployment.name.ifBlank { "legacy-md" }}\" || npm start")
            }.trimEnd()
        }
    }
}
