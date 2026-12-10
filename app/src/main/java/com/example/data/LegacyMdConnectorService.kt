package com.example.data

import android.os.SystemClock
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class LegacyMdConnectorService {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun nowLabel(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    private fun normalizeUrl(baseUrl: String, path: String): String {
        val cleanBase = baseUrl.trim().let {
            when {
                it.startsWith("http://") || it.startsWith("https://") -> it.trimEnd('/')
                else -> "https://${it.trimEnd('/')}"
            }
        }
        val cleanPath = if (path.isBlank() || path == "/") "" else "/${path.trim().trimStart('/')}"
        return "$cleanBase$cleanPath"
    }

    suspend fun fetchRepoTelemetry(): Result<RepoTelemetry> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/SAT-Limited-Organization/Legacy-MD")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Legacy-MD-Android-Connector")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("GitHub API HTTP ${response.code}")
                    )
                }
                val json = JSONObject(body)
                Result.success(
                    RepoTelemetry(
                        fullName = json.optString("full_name", "SAT-Limited-Organization/Legacy-MD"),
                        description = json.optString("description", "Multi-device WhatsApp bot built with Baileys"),
                        stars = json.optInt("stargazers_count", 0),
                        forks = json.optInt("forks_count", 0),
                        openIssues = json.optInt("open_issues_count", 0),
                        defaultBranch = json.optString("default_branch", "main"),
                        language = json.optString("language", "JavaScript"),
                        pushedAt = json.optString("pushed_at", "").take(10),
                        htmlUrl = json.optString("html_url", "https://github.com/SAT-Limited-Organization/Legacy-MD"),
                        isLiveFetched = true
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun probeEndpoint(baseUrl: String, path: String = "/"): ConnectorProbeResult =
        withContext(Dispatchers.IO) {
            val targetUrl = normalizeUrl(baseUrl, path)
            val startMs = SystemClock.elapsedRealtime()
            try {
                val request = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "Legacy-MD-Android-Connector")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                    val rawBody = response.body?.string().orEmpty()
                    val snippet = rawBody
                        .replace(Regex("<[^>]*>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .take(360)
                        .ifBlank { "(Empty response body, HTTP ${response.code})" }

                    ConnectorProbeResult(
                        success = response.isSuccessful,
                        statusCode = response.code,
                        latencyMs = latency,
                        urlTested = targetUrl,
                        bodySnippet = snippet,
                        timestampLabel = nowLabel()
                    )
                }
            } catch (e: Exception) {
                val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                ConnectorProbeResult(
                    success = false,
                    statusCode = 0,
                    latencyMs = latency,
                    urlTested = targetUrl,
                    bodySnippet = e.localizedMessage ?: "Connection failed",
                    timestampLabel = nowLabel()
                )
            }
        }

    suspend fun requestPairingCode(
        baseUrl: String,
        pairingPath: String,
        phoneNumber: String
    ): ConnectorProbeResult = withContext(Dispatchers.IO) {
        val cleanPhone = phoneNumber.filter { it.isDigit() }
        val encoded = URLEncoder.encode(cleanPhone, "UTF-8")
        val primaryPath = pairingPath.ifBlank { "/code" }
        val primaryResult = executePairingGet(baseUrl, primaryPath, encoded)

        if (primaryResult.statusCode == 404) {
            val altPath = if (primaryPath.trim('/') == "code") "/pair" else "/code"
            val altResult = executePairingGet(baseUrl, altPath, encoded)
            if (altResult.success || altResult.extractedPairingCode != null) {
                return@withContext altResult
            }
        }
        primaryResult
    }

    suspend fun fetchQrCode(
        baseUrl: String,
        qrPath: String = "/qr"
    ): Pair<ConnectorProbeResult, ByteArray?> = withContext(Dispatchers.IO) {
        val primaryPath = qrPath.ifBlank { "/qr" }
        val primary = executeQrGet(baseUrl, primaryPath)
        if (primary.second != null || primary.first.statusCode != 404) {
            return@withContext primary
        }
        val fallbacks = listOf("/server", "/qr-code", "/scan").filter { it != primaryPath }
        for (alt in fallbacks) {
            val res = executeQrGet(baseUrl, alt)
            if (res.second != null || res.first.success) {
                return@withContext res
            }
        }
        primary
    }

    private fun executeQrGet(
        baseUrl: String,
        path: String
    ): Pair<ConnectorProbeResult, ByteArray?> {
        val targetUrl = normalizeUrl(baseUrl, path)
        val startMs = SystemClock.elapsedRealtime()
        return try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Accept", "image/png, image/*, application/json, text/html, */*")
                .header("User-Agent", "Legacy-MD-Android-Connector")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val rawBytes = response.body?.bytes() ?: ByteArray(0)

                if (response.isSuccessful && contentType.startsWith("image/") && rawBytes.isNotEmpty()) {
                    return ConnectorProbeResult(
                        success = true,
                        statusCode = response.code,
                        latencyMs = latency,
                        urlTested = targetUrl,
                        bodySnippet = "QR image received (${rawBytes.size} bytes, $contentType)",
                        timestampLabel = nowLabel()
                    ) to rawBytes
                }

                val text = rawBytes.toString(Charsets.UTF_8)
                val decodedBytes = extractBase64ImageBytes(text)
                val snippet = if (decodedBytes != null) {
                    "QR image decoded (${decodedBytes.size} bytes)"
                } else {
                    text.replace(Regex("<[^>]*>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .take(360)
                        .ifBlank { "HTTP ${response.code}" }
                }

                ConnectorProbeResult(
                    success = response.isSuccessful,
                    statusCode = response.code,
                    latencyMs = latency,
                    urlTested = targetUrl,
                    bodySnippet = snippet,
                    timestampLabel = nowLabel()
                ) to decodedBytes
            }
        } catch (e: Exception) {
            val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            ConnectorProbeResult(
                success = false,
                statusCode = 0,
                latencyMs = latency,
                urlTested = targetUrl,
                bodySnippet = e.localizedMessage ?: "QR fetch failed",
                timestampLabel = nowLabel()
            ) to null
        }
    }

    private fun extractBase64ImageBytes(text: String): ByteArray? {
        val dataUriRegex = Regex("data:image/[a-zA-Z0-9+.-]+;base64,([A-Za-z0-9+/=\\s]+)")
        val match = dataUriRegex.find(text)
        if (match != null) {
            val b64 = match.groupValues[1].replace("\\s".toRegex(), "")
            return runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
        }
        val trimmed = text.trim()
        if (trimmed.startsWith("{")) {
            runCatching {
                val json = JSONObject(trimmed)
                for (key in listOf("qr", "qrCode", "qr_code", "image")) {
                    val raw = json.optString(key, "").trim()
                    if (raw.isNotBlank()) {
                        val clean = raw.substringAfter("base64,", raw).replace("\\s".toRegex(), "")
                        return Base64.decode(clean, Base64.DEFAULT)
                    }
                }
            }
        }
        return null
    }

    private fun executePairingGet(
        baseUrl: String,
        path: String,
        encodedPhone: String
    ): ConnectorProbeResult {
        val targetUrl = "${normalizeUrl(baseUrl, path)}?number=$encodedPhone"
        val startMs = SystemClock.elapsedRealtime()
        return try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Accept", "application/json, text/plain, */*")
                .header("User-Agent", "Legacy-MD-Android-Connector")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                val rawBody = response.body?.string().orEmpty()
                val extractedCode = tryExtractPairingCode(rawBody)
                val snippet = rawBody
                    .replace(Regex("<[^>]*>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(400)
                    .ifBlank { "HTTP ${response.code}" }

                ConnectorProbeResult(
                    success = response.isSuccessful,
                    statusCode = response.code,
                    latencyMs = latency,
                    urlTested = targetUrl,
                    bodySnippet = snippet,
                    extractedPairingCode = extractedCode,
                    timestampLabel = nowLabel()
                )
            }
        } catch (e: Exception) {
            val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            ConnectorProbeResult(
                success = false,
                statusCode = 0,
                latencyMs = latency,
                urlTested = targetUrl,
                bodySnippet = e.localizedMessage ?: "Pairing request failed",
                timestampLabel = nowLabel()
            )
        }
    }

    suspend fun dispatchWebhook(
        baseUrl: String,
        path: String,
        method: String,
        jsonBody: String
    ): ConnectorProbeResult = withContext(Dispatchers.IO) {
        val targetUrl = normalizeUrl(baseUrl, path)
        val startMs = SystemClock.elapsedRealtime()
        try {
            val builder = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "Legacy-MD-Android-Connector")

            if (method.equals("POST", ignoreCase = true)) {
                val mediaType = "application/json; charset=utf-8".toMediaType()
                builder.post(jsonBody.ifBlank { "{}" }.toRequestBody(mediaType))
            } else {
                builder.get()
            }

            client.newCall(builder.build()).execute().use { response ->
                val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                val rawBody = response.body?.string().orEmpty()
                ConnectorProbeResult(
                    success = response.isSuccessful,
                    statusCode = response.code,
                    latencyMs = latency,
                    urlTested = targetUrl,
                    bodySnippet = rawBody.trim().take(400).ifBlank { "HTTP ${response.code}" },
                    timestampLabel = nowLabel()
                )
            }
        } catch (e: Exception) {
            val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            ConnectorProbeResult(
                success = false,
                statusCode = 0,
                latencyMs = latency,
                urlTested = targetUrl,
                bodySnippet = e.localizedMessage ?: "Request dispatch failed",
                timestampLabel = nowLabel()
            )
        }
    }

    suspend fun pushSessionToBot(
        baseUrl: String,
        path: String,
        mode: SessionConnectorMode,
        sessionId: String,
        credentialsJson: String
    ): ConnectorProbeResult = withContext(Dispatchers.IO) {
        val targetUrl = normalizeUrl(baseUrl, path.ifBlank { "/api/session" })
        val startMs = SystemClock.elapsedRealtime()
        try {
            val payload = JSONObject().apply {
                put("mode", mode.name)
                if (sessionId.isNotBlank()) {
                    put("sessionId", sessionId.trim())
                }
                if (credentialsJson.isNotBlank()) {
                    runCatching { JSONObject(credentialsJson) }
                        .onSuccess { put("creds", it) }
                        .onFailure { put("credsRaw", credentialsJson.trim()) }
                }
            }.toString()

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val request = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "Legacy-MD-Android-Connector")
                .post(payload.toRequestBody(mediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                val rawBody = response.body?.string().orEmpty()
                val snippet = rawBody
                    .replace(Regex("<[^>]*>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(360)
                    .ifBlank { "HTTP ${response.code}" }

                ConnectorProbeResult(
                    success = response.isSuccessful,
                    statusCode = response.code,
                    latencyMs = latency,
                    urlTested = targetUrl,
                    bodySnippet = snippet,
                    timestampLabel = nowLabel()
                )
            }
        } catch (e: Exception) {
            val latency = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            ConnectorProbeResult(
                success = false,
                statusCode = 0,
                latencyMs = latency,
                urlTested = targetUrl,
                bodySnippet = e.localizedMessage ?: "Session push failed",
                timestampLabel = nowLabel()
            )
        }
    }

    private fun tryExtractPairingCode(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            try {
                val obj = JSONObject(trimmed)
                for (key in listOf("code", "pairCode", "pairingCode", "pairing_code", "pair_code")) {
                    val value = obj.optString(key, "").trim()
                    if (value.isNotBlank()) return value
                }
            } catch (_: Exception) {
            }
        }
        val hyphenRegex = Regex("\\b[A-Z0-9]{4}-[A-Z0-9]{4}\\b")
        hyphenRegex.find(trimmed)?.let { return it.value }
        val plainText = trimmed.replace(Regex("<[^>]*>"), " ")
        val eightCharRegex = Regex("\\b[A-Z0-9]{8}\\b")
        return eightCharRegex.find(plainText)?.value
    }
}
