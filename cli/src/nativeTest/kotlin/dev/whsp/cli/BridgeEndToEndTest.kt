package dev.whsp.cli

import dev.whsp.client.AccountClient
import dev.whsp.client.RelayClient
import dev.whsp.client.ServerUrl
import dev.whsp.client.configureWhsp
import dev.whsp.core.MinVersions
import dev.whsp.core.WhspCrypto
import dev.whsp.server.ServerConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `whsp bridge` on a local port in front of a real whsp server: what it takes in arrives sealed, and refusals come back. */
class BridgeEndToEndTest {
    @Test
    fun `a notification sent to the bridge opens with the secret key`() = withBridge { http, relay, bridge ->
        val keys = relay.ownedTopic(http)
        val sent = http.post("$bridge/${keys.publicKey}") {
            header("X-Title", "Deploy")
            header("X-Priority", "high")
            header("X-Tags", "ci")
            setBody("Release v1.0 is live")
        }
        assertEquals(200, sent.status.value, sent.bodyAsText())
        assertEquals("message", sent.json().getValue("event").jsonPrimitive.content)

        val sub = runCli(http, "sub", "--server", relay.url, "--sec", keys.privateKey, "--once")
        assertEquals(ExitCode.OK, sub.code, sub.err.joinToString("\n"))
        assertTrue(sub.out.single().endsWith("[high] Deploy: Release v1.0 is live #ci"), sub.out.single())
    }

    @Test
    fun `a get to publish arrives as its query says`() = withBridge { http, relay, bridge ->
        val keys = relay.ownedTopic(http)
        val sent = http.get("$bridge/${keys.publicKey}/publish?message=Door+open&title=Front%20door")
        assertEquals(200, sent.status.value, sent.bodyAsText())

        val sub = runCli(http, "sub", "--server", relay.url, "--sec", keys.privateKey, "--once")
        assertTrue(sub.out.single().endsWith("Front door: Door open"), sub.out.single())
    }

    @Test
    fun `the relay's refusal of a topic no account holds comes back through the bridge`() = withBridge { http, _, bridge ->
        val unregistered = WhspCrypto.generateTopicKeyPair()
        val sent = http.post("$bridge/${unregistered.publicKey}") { setBody("Hi") }
        assertEquals(404, sent.status.value)
        assertEquals("unknown_topic", sent.json().getValue("error").jsonPrimitive.content)
    }

    @Test
    fun `the daily cap of the relay comes back through the bridge with its limit and wait`() = withBridge(ServerConfig(dailyMessages = 1)) {
            http,
            relay,
            bridge,
        ->
        val keys = relay.ownedTopic(http)
        assertEquals(200, http.post("$bridge/${keys.publicKey}") { setBody("first") }.status.value)
        val refused = http.post("$bridge/${keys.publicKey}") { setBody("second") }
        assertEquals(403, refused.status.value)
        assertEquals("daily_limit", refused.json().getValue("error").jsonPrimitive.content)
        assertEquals(1, refused.json().getValue("limit").jsonPrimitive.int)
        assertTrue((refused.headers[HttpHeaders.RetryAfter]?.toLongOrNull() ?: 0) > 0, refused.headers.toString())
    }

    @Test
    fun `a body too large to seal is refused before it reaches the relay`() = withBridge { http, relay, bridge ->
        val keys = relay.ownedTopic(http)
        val sent = http.post("$bridge/${keys.publicKey}") { setBody("x".repeat(Bridge.MAX_BODY_BYTES + 1)) }
        assertEquals(413, sent.status.value)
        assertEquals("payload_too_large", sent.json().getValue("error").jsonPrimitive.content)
    }

    @Test
    fun `a wrong method names the ones the path takes`() = withBridge { http, relay, bridge ->
        val keys = relay.ownedTopic(http)
        val sent = http.get("$bridge/${keys.publicKey}")
        assertEquals(405, sent.status.value)
        assertEquals("POST, PUT", sent.headers[HttpHeaders.Allow])
        assertEquals("method_not_allowed", sent.json().getValue("error").jsonPrimitive.content)
    }

    @Test
    fun `health answers without a key`() = withBridge { http, _, bridge ->
        val health = http.get("$bridge/health")
        assertEquals(200, health.status.value)
        assertEquals("whsp-bridge", health.json().getValue("service").jsonPrimitive.content)
    }

    @Test
    fun `a bridge under the relay's minimum says so and passes the refusal on`() = withRelay(config = bridgeMinimum("99.0.0")) { http, relay ->
        val server = ServerUrl.parse(relay.url)
        val keys = relay.ownedTopic(http)
        HttpClient { configureWhsp(clientFor(listOf("bridge"))) }.use { bridgeHttp ->
            val console = RecordingConsole()
            val minimum: suspend () -> String? = { AccountClient(bridgeHttp, server).config().minVersions.bridge }
            val bridge = Bridge(RelayClient(bridgeHttp, server), console, nowMs = { 1_800_000_000_000L }, minimum = minimum)
            assertTrue(bridge.checkVersion(server))
            assertEquals(
                "whsp bridge: update required: this bridge ($VERSION) is too old for ${relay.url}, which needs 99.0.0 or later: " +
                    "pull the new image and recreate the container",
                console.err.single(),
            )
            val port = bridge.start("127.0.0.1", 0)
            try {
                val sent = http.post("http://127.0.0.1:$port/${keys.publicKey}") { setBody("Hi") }
                assertEquals(426, sent.status.value)
                assertEquals("update_required", sent.json().getValue("error").jsonPrimitive.content)
                assertEquals("whsp bridge: refused 426 update_required", console.err.last())
            } finally {
                bridge.stop()
            }
        }
    }

    @Test
    fun `a bridge at the relay's minimum says nothing`() = withRelay(config = bridgeMinimum(VERSION)) { http, relay ->
        val console = RecordingConsole()
        val server = ServerUrl.parse(relay.url)
        val bridge = Bridge(RelayClient(http, server), console, nowMs = { 0L }, minimum = { AccountClient(http, server).config().minVersions.bridge })
        assertFalse(bridge.checkVersion(server))
        assertEquals(emptyList(), console.err)
    }

    private fun bridgeMinimum(version: String) = ServerConfig(minVersions = MinVersions(bridge = version))

    private suspend fun HttpResponse.json(): JsonObject = cliJson.parseToJsonElement(bodyAsText()).jsonObject

    /** Runs [block] with a bridge on a free local port in front of a fresh [LocalRelay], stopped afterwards. */
    private fun withBridge(config: ServerConfig = ServerConfig(), block: suspend (http: HttpClient, relay: LocalRelay, bridge: String) -> Unit) =
        withRelay(config = config) { http, relay ->
            val bridge = Bridge(RelayClient(http, ServerUrl.parse(relay.url)), RecordingConsole(), nowMs = { 1_800_000_000_000L })
            val port = bridge.start("127.0.0.1", 0)
            try {
                block(http, relay, "http://127.0.0.1:$port")
            } finally {
                bridge.stop()
            }
        }
}
