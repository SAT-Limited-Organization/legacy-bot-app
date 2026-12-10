package com.example.ui.viewmodels

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BotDeployment
import com.example.data.HostingPlatform
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.UUID

enum class AssistantRole(
    val title: String,
    val badge: String,
    val systemPrompt: String,
    val starterPrompts: List<String>
) {
    DEPLOY_ENGINEER(
        title = "Deploy Engineer",
        badge = "Hosting",
        systemPrompt = """
            You are a senior DevOps and WhatsApp bot deployment engineer specializing in the open-source repository SAT-Limited-Organization/Legacy-MD (built on Node.js and Baileys Multi-Device).
            The official bot code and SESSION_ID obtainer website is https://legacy-bot-pair-code.onrender.com/, which supports both QR code and character pair code linking.
            After connecting WhatsApp, Legacy-MD returns 2 session connectors: (1) a defused Base64 SESSION_ID string (used in .env / PaaS environment variables) and (2) a creds.json credentials file (placed in the bot's session/creds.json folder). Both can connect the bot code to WhatsApp.
            Guide users concisely through deploying Legacy-MD on Render, Koyeb, Railway, Heroku, Docker/VPS, and Android Termux.
            Always focus on accurate Node.js LTS requirements, ffmpeg/imagemagick dependencies, PORT binding for PaaS health checks, wiring SESSION_ID or session/creds.json, and preventing free-tier sleep timeouts.
            Keep answers practical, structured, and easy to copy-paste.
        """.trimIndent(),
        starterPrompts = listOf(
            "Walk me through deploying Legacy-MD on Render without sleep timeouts",
            "Should I connect using the defused Base64 SESSION_ID or creds.json?",
            "Give me a clean Dockerfile and PM2 setup for Ubuntu VPS"
        )
    ),
    PAIRING_DOCTOR(
        title = "Pair & Session Doctor",
        badge = "Baileys",
        systemPrompt = """
            You are a Baileys WhatsApp Web Multi-Device specialist troubleshooting SAT-Limited-Organization/Legacy-MD connections.
            The official pairing and SESSION_ID obtainer portal is https://legacy-bot-pair-code.onrender.com/ (supports both QR code and character pair code).
            After WhatsApp links, users receive 2 session connectors: a defused Base64 SESSION_ID and a creds.json credentials file; either can link bot code <-> session ID <-> WhatsApp.
            Help users diagnose 8-character pairing code issues, QR scan timeouts, defused Base64 decoding, creds.json placement (session/creds.json), and Baileys disconnect reasons (401 loggedOut, 408 timeout, 428 connectionClosed, 515 restartRequired).
            Provide concrete diagnostic steps and safe auth-folder recovery instructions.
        """.trimIndent(),
        starterPrompts = listOf(
            "My 8-character pairing code expires before linking — how do I fix it?",
            "Legacy-MD keeps throwing Baileys 401 or 515 disconnect loops",
            "Where do I put creds.json vs defused Base64 SESSION_ID?"
        )
    ),
    CONFIG_TUNER(
        title = "Config & Env Tuner",
        badge = ".env",
        systemPrompt = """
            You are a configuration specialist for SAT-Limited-Organization/Legacy-MD.
            Advise users on safe production settings for BOT_NAME, OWNER_NUMBER, PREFIX, MODE (public/private), SESSION_ID (defused Base64) vs creds.json credentials file, AUTO_READ, AUTO_STATUS_VIEW, ALWAYS_ONLINE, ANTI_DELETE, and DATABASE_URL (MongoDB/PostgreSQL).
            Explain trade-offs around WhatsApp rate limits and anti-ban best practices.
        """.trimIndent(),
        starterPrompts = listOf(
            "What are the safest .env settings to avoid WhatsApp rate limits?",
            "Should I use public or private MODE with multiple admins?",
            "How do I wire MongoDB DATABASE_URL for persistent bot state?"
        )
    ),
    PLUGIN_ARCHITECT(
        title = "Plugin Coder",
        badge = "Node.js",
        systemPrompt = """
            You are a Node.js JavaScript plugin developer for SAT-Limited-Organization/Legacy-MD using @whiskeysockets/baileys.
            Help users design modular command plugins, message listeners, media/sticker handlers, and HTTP webhook/session endpoints cleanly.
            Write clean, modern async/await JavaScript examples with input validation and error handling.
        """.trimIndent(),
        starterPrompts = listOf(
            "Write a Legacy-MD command plugin that checks server uptime and ping",
            "How do I add an Express /health and /api/session endpoint for the Android connector?",
            "Show me a safe Baileys group welcome message handler"
        )
    )
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val roleTitle: String = "",
    val isStreaming: Boolean = false
)

class GeminiBotViewModel : ViewModel() {

    private val _selectedRole = MutableStateFlow(AssistantRole.DEPLOY_ENGINEER)
    val selectedRole: StateFlow<AssistantRole> = _selectedRole.asStateFlow()

    private val _fastMode = MutableStateFlow(false)
    val fastMode: StateFlow<Boolean> = _fastMode.asStateFlow()

    private val _attachDeploymentContext = MutableStateFlow(true)
    val attachDeploymentContext: StateFlow<Boolean> = _attachDeploymentContext.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                isUser = false,
                text = "Ready to help you deploy, pair, and debug SAT-Limited-Organization/Legacy-MD. Pick a specialty role above or ask any question below.",
                roleTitle = AssistantRole.DEPLOY_ENGINEER.title
            )
        )
    )
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val conversationHistory = mutableListOf<Content>()

    private val primaryModelsByRole = mutableMapOf<AssistantRole, GenerativeModel>()
    private val fallbackModelsByRole = mutableMapOf<AssistantRole, GenerativeModel>()

    private fun getPrimaryModel(role: AssistantRole): GenerativeModel =
        primaryModelsByRole.getOrPut(role) {
            Firebase.ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.LOW
                    }
                },
                systemInstruction = content { text(role.systemPrompt) }
            )
        }

    private fun getFallbackModel(role: AssistantRole): GenerativeModel =
        fallbackModelsByRole.getOrPut(role) {
            Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.MINIMAL
                    }
                },
                systemInstruction = content { text(role.systemPrompt) }
            )
        }

    fun selectRole(role: AssistantRole) {
        if (_selectedRole.value == role) return
        _selectedRole.value = role
        _errorMessage.value = null
    }

    fun toggleFastMode() {
        _fastMode.value = !_fastMode.value
    }

    fun toggleAttachContext() {
        _attachDeploymentContext.value = !_attachDeploymentContext.value
    }

    fun clearChat() {
        conversationHistory.clear()
        _errorMessage.value = null
        _messages.value = listOf(
            ChatMessage(
                isUser = false,
                text = "Started a fresh conversation as ${_selectedRole.value.title}. How can I help with your Legacy-MD bot?",
                roleTitle = _selectedRole.value.title
            )
        )
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    fun sendMessage(
        rawUserText: String,
        activeDeployment: BotDeployment?
    ) {
        val userText = rawUserText.trim()
        if (userText.isBlank() || _isGenerating.value) return

        val role = _selectedRole.value
        val useFastOnly = _fastMode.value
        _errorMessage.value = null

        val userBubble = ChatMessage(isUser = true, text = userText)
        val streamingId = UUID.randomUUID().toString()
        val pendingBubble = ChatMessage(
            id = streamingId,
            isUser = false,
            text = "",
            roleTitle = role.title,
            isStreaming = true
        )
        _messages.value = _messages.value + userBubble + pendingBubble
        _isGenerating.value = true

        val promptForModel = buildPromptWithContext(userText, activeDeployment)
        val historySnapshot = conversationHistory.toList()

        viewModelScope.launch {
            try {
                val replyText = if (useFastOnly) {
                    withTimeout(FALLBACK_TIMEOUT_MS) {
                        streamChatTurn(getFallbackModel(role), historySnapshot, promptForModel, streamingId)
                    }
                } else {
                    runWithFallback(
                        primary = getPrimaryModel(role),
                        fallback = getFallbackModel(role)
                    ) { model ->
                        streamChatTurn(model, historySnapshot, promptForModel, streamingId)
                    }
                }

                if (replyText.isNotBlank()) {
                    conversationHistory.add(content("user") { text(promptForModel) })
                    conversationHistory.add(content("model") { text(replyText) })
                    finalizeStreamingBubble(streamingId, replyText)
                } else {
                    removeBubble(streamingId)
                    _errorMessage.value = "Gemini returned an empty response. Please try again."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat generation timed out", e)
                removeBubble(streamingId)
                _errorMessage.value = "Request timed out. Try Fast mode or shorten your prompt."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat generation failed", e)
                removeBubble(streamingId)
                _errorMessage.value = e.localizedMessage ?: "Failed to generate response."
            } finally {
                _isGenerating.value = false
            }
        }
    }

    private suspend fun streamChatTurn(
        model: GenerativeModel,
        historySnapshot: List<Content>,
        prompt: String,
        streamingId: String
    ): String {
        val chat = model.startChat(history = historySnapshot)
        val buffer = StringBuilder()
        chat.sendMessageStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                updateStreamingBubble(streamingId, buffer.toString())
            }
        }
        return buffer.toString()
    }

    private fun updateStreamingBubble(id: String, text: String) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == id) msg.copy(text = text) else msg
        }
    }

    private fun finalizeStreamingBubble(id: String, finalText: String) {
        _messages.value = _messages.value.map { msg ->
            if (msg.id == id) msg.copy(text = finalText, isStreaming = false) else msg
        }
    }

    private fun removeBubble(id: String) {
        _messages.value = _messages.value.filterNot { it.id == id }
    }

    private fun buildPromptWithContext(userText: String, deployment: BotDeployment?): String {
        if (!_attachDeploymentContext.value || deployment == null) return userText
        val platformName = HostingPlatform.fromRaw(deployment.platform).displayName
        val modeLabel = com.example.data.SessionConnectorMode.fromRaw(deployment.sessionConnectorMode).label
        return buildString {
            appendLine("[Active Legacy-MD Deployment Context]")
            appendLine("- Name: ${deployment.name}")
            appendLine("- Platform: $platformName")
            appendLine("- Endpoint URL: ${deployment.endpointUrl.ifBlank { "Not set" }}")
            appendLine("- Prefix: ${deployment.prefix} | Mode: ${deployment.botMode}")
            appendLine("- Session connector mode: $modeLabel")
            appendLine("- Defused Base64 SESSION_ID set: ${deployment.sessionId.isNotBlank()} | creds.json attached: ${deployment.credentialsJson.isNotBlank()}")
            appendLine("- Last status: ${deployment.connectionStatus} (${deployment.lastPingMessage})")
            appendLine()
            append(userText)
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back to gemini-3.5-flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private companion object {
        const val TAG = "GeminiBotVM"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
