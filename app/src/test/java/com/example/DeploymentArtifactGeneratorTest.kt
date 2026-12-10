package com.example

import com.example.data.BotDeployment
import com.example.data.DeploymentArtifactGenerator
import com.example.data.HostingPlatform
import com.example.data.SessionCodec
import com.example.data.SessionConnectorMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeploymentArtifactGeneratorTest {

    @Test
    fun `env generator includes Legacy-MD repo and configured vars`() {
        val dep = BotDeployment(
            name = "MyLegacyBot",
            platform = HostingPlatform.RENDER.name,
            ownerNumber = "263771234567",
            prefix = "!",
            botMode = "private",
            sessionConnectorMode = SessionConnectorMode.BASE64.name,
            sessionId = "Legacy-MD~SESSION_XYZ",
            autoRead = true,
            antiDelete = true
        )
        val env = DeploymentArtifactGenerator.generateEnvFile(dep)
        assertTrue(env.contains("SAT-Limited-Organization/Legacy-MD.git"))
        assertTrue(env.contains("BOT_NAME=MyLegacyBot"))
        assertTrue(env.contains("PREFIX=!"))
        assertTrue(env.contains("MODE=private"))
        assertTrue(env.contains("SESSION_ID=Legacy-MD~SESSION_XYZ"))
        assertTrue(env.contains("AUTO_READ=true"))
        assertTrue(env.contains("ANTI_DELETE=true"))
    }

    @Test
    fun `docker compose generator targets Legacy-MD git url and mounts session volume when creds attached`() {
        val dep = BotDeployment(
            name = "Prod Bot",
            sessionConnectorMode = SessionConnectorMode.BOTH.name,
            credentialsJson = "{\"noiseKey\":{\"private\":\"abc\"}}"
        )
        val compose = DeploymentArtifactGenerator.generateDockerCompose(dep)
        assertTrue(compose.contains("container_name: prod-bot"))
        assertTrue(compose.contains("https://github.com/SAT-Limited-Organization/Legacy-MD.git"))
        assertTrue(compose.contains("./session:/app/session"))
    }

    @Test
    fun `deploy script writes session creds json file when creds connector is used`() {
        val creds = """{"me":{"id":"263771234567@s.whatsapp.net","name":"LegacyOwner"}}"""
        val dep = BotDeployment(
            name = "VpsNode",
            platform = HostingPlatform.VPS_DOCKER.name,
            sessionConnectorMode = SessionConnectorMode.CREDS_FILE.name,
            credentialsJson = creds
        )
        val script = DeploymentArtifactGenerator.generateShellDeployScript(dep)
        assertTrue(script.contains("mkdir -p session sessions"))
        assertTrue(script.contains("cat <<'LEGACY_CREDS_EOF' > session/creds.json"))
        assertTrue(script.contains("LegacyOwner"))
    }

    @Test
    fun `session codec round trips creds json and defused base64 and extracts linked account`() {
        val rawCreds = """{"noiseKey":{"public":"pk123"},"me":{"id":"263771234567:12@s.whatsapp.net","name":"BotHost"}}"""
        val encoded = SessionCodec.encodeCredsToDefusedBase64(rawCreds).getOrThrow()
        assertTrue(encoded.startsWith("Legacy-MD~"))

        val decoded = SessionCodec.decodeDefusedBase64ToCreds(encoded).getOrThrow()
        assertTrue(decoded.contains("263771234567:12@s.whatsapp.net"))

        val diag = SessionCodec.diagnose(encoded, rawCreds)
        assertTrue(diag.hasBase64)
        assertTrue(diag.hasCredsJson)
        assertTrue(diag.base64Valid)
        assertTrue(diag.credsJsonValid)
        assertEquals("BotHost (+263771234567)", diag.linkedAccountLabel)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `session codec inflates zlib compressed defused base64 session`() {
        val json = """{"registrationId":42,"me":{"id":"15551234567@s.whatsapp.net"}}"""
        val compressed = ByteArrayOutputStream().use { baos ->
            DeflaterOutputStream(baos).use { dos ->
                dos.write(json.toByteArray(Charsets.UTF_8))
            }
            baos.toByteArray()
        }
        val token = "Legacy-MD~${Base64.Default.encode(compressed)}"
        val decoded = SessionCodec.decodeDefusedBase64ToCreds(token).getOrThrow()
        assertTrue(decoded.contains("\"registrationId\": 42"))
    }
}
