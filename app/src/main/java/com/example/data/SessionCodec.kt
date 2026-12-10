package com.example.data

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class SessionDiagnostics(
    val hasBase64: Boolean = false,
    val hasCredsJson: Boolean = false,
    val base64Valid: Boolean = false,
    val credsJsonValid: Boolean = false,
    val linkedAccountLabel: String = "",
    val summaryLabel: String = "No session linked yet"
)

@OptIn(ExperimentalEncodingApi::class)
object SessionCodec {
    const val DEFAULT_PREFIX = "Legacy-MD~"

    fun stripPrefix(rawSessionId: String): String {
        val trimmed = rawSessionId.trim()
        return when {
            ":::" in trimmed -> trimmed.substringAfter(":::").trim()
            "~" in trimmed -> trimmed.substringAfter("~").trim()
            else -> trimmed
        }
    }

    fun encodeCredsToDefusedBase64(
        credsJson: String,
        prefix: String = DEFAULT_PREFIX
    ): Result<String> = runCatching {
        val trimmed = credsJson.trim()
        require(trimmed.isNotBlank()) { "Paste or import creds.json first." }
        val parsed = JSONObject(trimmed)
        val compact = parsed.toString()
        val encoded = Base64.Default.encode(compact.toByteArray(Charsets.UTF_8))
        if (prefix.isBlank()) encoded else "${prefix.trim()}$encoded"
    }

    fun decodeDefusedBase64ToCreds(sessionId: String): Result<String> = runCatching {
        val payload = stripPrefix(sessionId).replace(Regex("\\s+"), "")
        require(payload.isNotBlank()) { "Enter a defused Base64 SESSION_ID first." }

        val decodedBytes = decodeFlexibleBase64(payload)
        val jsonText = inflateIfCompressed(decodedBytes).toString(Charsets.UTF_8).trim()
        val parsed = JSONObject(jsonText)
        parsed.toString(2)
    }

    fun validateCredsJson(rawJson: String): Result<String> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotBlank()) { "creds.json is empty." }
        val obj = JSONObject(trimmed)
        obj.toString(2)
    }

    fun diagnose(sessionId: String, credentialsJson: String): SessionDiagnostics {
        val hasBase64 = sessionId.isNotBlank()
        val hasCreds = credentialsJson.isNotBlank()

        val decodedFromBase64 = if (hasBase64) decodeDefusedBase64ToCreds(sessionId).getOrNull() else null
        val validatedCreds = if (hasCreds) validateCredsJson(credentialsJson).getOrNull() else null

        val base64Valid = decodedFromBase64 != null || (hasBase64 && looksLikeRawBase64Token(sessionId))
        val credsValid = validatedCreds != null

        val inspectSource = validatedCreds ?: decodedFromBase64
        val linkedLabel = inspectSource?.let(::extractWhatsAppAccountLabel).orEmpty()

        val summary = when {
            hasBase64 && hasCreds -> "Dual armed: Defused Base64 + creds.json"
            hasBase64 -> if (decodedFromBase64 != null) "Defused Base64 verified" else "Defused Base64 set"
            hasCreds -> if (credsValid) "creds.json verified" else "creds.json attached"
            else -> "No session linked yet"
        }

        return SessionDiagnostics(
            hasBase64 = hasBase64,
            hasCredsJson = hasCreds,
            base64Valid = base64Valid,
            credsJsonValid = credsValid,
            linkedAccountLabel = linkedLabel,
            summaryLabel = summary
        )
    }

    private fun extractWhatsAppAccountLabel(jsonText: String): String {
        return runCatching {
            val obj = JSONObject(jsonText)
            val me = obj.optJSONObject("me") ?: return ""
            val rawId = me.optString("id", "").substringBefore(":").substringBefore("@")
            val name = me.optString("name", "").trim()
            when {
                name.isNotBlank() && rawId.isNotBlank() -> "$name (+$rawId)"
                rawId.isNotBlank() -> "+$rawId"
                name.isNotBlank() -> name
                else -> ""
            }
        }.getOrDefault("")
    }

    private fun looksLikeRawBase64Token(raw: String): Boolean {
        val stripped = stripPrefix(raw).replace(Regex("\\s+"), "")
        return stripped.length >= 16 && stripped.matches(Regex("^[A-Za-z0-9+/=_-]+$"))
    }

    private fun decodeFlexibleBase64(raw: String): ByteArray {
        val normalized = raw
            .replace('-', '+')
            .replace('_', '/')
            .let { s ->
                val rem = s.length % 4
                if (rem == 0) s else s + "=".repeat(4 - rem)
            }
        return Base64.Default.decode(normalized)
    }

    private fun inflateIfCompressed(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // GZIP magic bytes 0x1F 0x8B
            if (b0 == 0x1F && b1 == 0x8B) {
                return runCatching {
                    GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
                }.getOrDefault(bytes)
            }
            // ZLIB header 0x78 (0x01, 0x5E, 0x9C, 0xDA)
            if (b0 == 0x78 && (b1 == 0x01 || b1 == 0x5E || b1 == 0x9C || b1 == 0xDA)) {
                return runCatching {
                    val out = ByteArrayOutputStream()
                    InflaterInputStream(ByteArrayInputStream(bytes)).use { input ->
                        input.copyTo(out)
                    }
                    out.toByteArray()
                }.getOrDefault(bytes)
            }
        }
        return bytes
    }
}
