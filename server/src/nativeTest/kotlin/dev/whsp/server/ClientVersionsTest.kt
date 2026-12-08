package dev.whsp.server

import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.MinVersions
import dev.whsp.core.RelayError
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.SyncedEvent
import dev.whsp.core.WhspClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ClientVersionsTest {
    private val cliOnly = ServerConfig(minVersions = MinVersions(cli = "1.3.0"))
    private val allThree = ServerConfig(minVersions = MinVersions(android = "1.4.0", ios = "1.3.0", cli = "1.3.2", bridge = "1.0.0"))

    @Test
    fun `config names each platform's minimum and is never checked`() = withServer(cliOnly) { _, client ->
        val config = client.get("/v1/config") { header(WhspClient.HEADER, "cli/1.0.0") }
        assertEquals(HttpStatusCode.OK, config.status)
        assertEquals(MinVersions(cli = "1.3.0"), config.body<ServerPublicConfig>().minVersions)
    }

    @Test
    fun `a client under its platform's minimum is refused with what it needs`() = withServer(cliOnly) { _, client ->
        val refused = client.post("/v1/auth/login") {
            header(WhspClient.HEADER, "cli/1.2.9")
            json()
            setBody("{}")
        }
        refused.assertError(HttpStatusCode.UpgradeRequired, "update_required")
        val error = refused.body<RelayError>()
        assertEquals("cli" to "1.3.0", error.platform to error.minVersion)
        assertEquals("This version of whsp is too old for this server. Update to 1.3.0 or later: https://whsp.dev/update", error.message)
        assertNull(refused.headers[HttpHeaders.Upgrade])
    }

    @Test
    fun `the key routes are checked for a client that names itself`() = withServer(cliOnly) { _, client ->
        val owned = client.ownedTopic()
        client.get("/v1/topics/${owned.topicId}/messages") { header(WhspClient.HEADER, "cli/1.2.0") }
            .assertError(HttpStatusCode.UpgradeRequired, "update_required")
        val sealed = client.post("/v1/topics/${owned.topicId}") {
            header(WhspClient.HEADER, "cli/1.2.0")
            json()
            setBody("{}")
        }
        sealed.assertError(HttpStatusCode.UpgradeRequired, "update_required")
    }

    @Test
    fun `a minimum is compared part by part and holds only its own platform`() = withServer(cliOnly) { _, client ->
        val owned = client.ownedTopic()
        for (named in listOf("cli/1.3.0", "cli/1.10.0", "android/0.1.0", "web/0.0.1", "cli/1.2", "nonsense")) {
            val response = client.get("/v1/account/topics") {
                bearer(owned.token)
                header(WhspClient.HEADER, named)
            }
            assertEquals(HttpStatusCode.OK, response.status, named)
        }
    }

    @Test
    fun `health the hook and preflights are never checked`() = withServer(cliOnly) { _, client ->
        val old = "cli/1.0.0"
        assertEquals(HttpStatusCode.OK, client.get("/health") { header(WhspClient.HEADER, old) }.status)
        val hook = client.post("/v1/hook/whsp_hook_nothing") {
            header(WhspClient.HEADER, old)
            setBody("Hi")
        }
        assertEquals(false, hook.status == HttpStatusCode.UpgradeRequired, "the hook was checked")
        val preflight = client.request("/v1/auth/login") {
            method = HttpMethod.Options
            header(WhspClient.HEADER, old)
        }
        assertEquals(false, preflight.status == HttpStatusCode.UpgradeRequired, "a preflight was checked")
    }

    @Test
    fun `a client that names none is let through until android ios and cli all have minimums`() =
        withServer(cliOnly.copy(minVersions = MinVersions(android = "1.3.0", cli = "1.3.0"))) { _, client ->
            val owned = client.ownedTopic()
            assertEquals(HttpStatusCode.OK, client.get("/v1/account/topics") { bearer(owned.token) }.status)
        }

    @Test
    fun `a signed-in client that names none is refused with the lowest of the three`() = withServer(allThree) { _, _ ->
        val current = namedClient("cli/1.3.2")
        val owned = current.ownedTopic()
        val anonymous = namedClient(null)
        val refused = anonymous.get("/v1/account/topics") { bearer(owned.token) }
        refused.assertError(HttpStatusCode.UpgradeRequired, "update_required")
        val error = refused.body<RelayError>()
        assertEquals(null to "1.3.0", error.platform to error.minVersion)

        // Without a session, and on the key routes, it never is: an old `whsp pub` can't be told from a script.
        assertEquals(HttpStatusCode.OK, anonymous.get("/v1/topics/${owned.topicId}/messages").status)
        anonymous.post("/v1/auth/login") {
            json()
            setBody("{}")
        }.assertError(HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `a minimum that isn't a version stops the server`() {
        assertEquals("1.3.0", ServerConfig.minVersion("WHSP_MIN_CLI_VERSION", "1.3.0"))
        assertNull(ServerConfig.minVersion("WHSP_MIN_CLI_VERSION", null))
        for (bad in listOf("1.3", "v1.3.0", "1.3.0-beta", "01.3.0")) {
            assertFailsWith<IllegalArgumentException>(bad) { ServerConfig.minVersion("WHSP_MIN_CLI_VERSION", bad) }
        }
    }

    @Test
    fun `the topic socket closes for a client under its minimum`() = withLiveServer(cliOnly) { _, client, ws ->
        val owned = client.ownedTopic()
        client.webSocket("$ws/v1/topics/${owned.topicId}/ws", request = { header(WhspClient.HEADER, "cli/1.2.0") }) {
            assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "update_required"), withTimeout(WAIT_MS) { closeReason.await() })
        }
        // A key route: naming no client is fine.
        client.webSocket("$ws/v1/topics/${owned.topicId}/ws") { assertEquals(SyncedEvent(owned.topicId), nextEvent()) }
    }

    @Test
    fun `the account socket reads the client from the handshake or else the subscribe frame`() = withLiveServer(cliOnly) { _, client, ws ->
        val owned = client.ownedTopic()
        val subscribe = LiveSubscribeFrame(token = owned.token, topicIds = listOf(owned.topicId))
        client.webSocket("$ws/v1/account/ws", request = { header(WhspClient.HEADER, "cli/1.2.0") }) { assertRefused() }
        client.webSocket("$ws/v1/account/ws") {
            send(Frame.Text(whspJson.encodeToString(subscribe.copy(client = "cli/1.2.0"))))
            assertRefused()
        }
        // The handshake's header wins over the frame's.
        client.webSocket("$ws/v1/account/ws", request = { header(WhspClient.HEADER, "cli/1.3.0") }) {
            send(Frame.Text(whspJson.encodeToString(subscribe.copy(client = "cli/1.2.0"))))
            assertEquals(SyncedEvent(owned.topicId), nextEvent())
        }
        client.webSocket("$ws/v1/account/ws") {
            send(Frame.Text(whspJson.encodeToString(subscribe.copy(client = "web/1.3.0"))))
            assertEquals(SyncedEvent(owned.topicId), nextEvent())
        }
    }

    private suspend fun DefaultClientWebSocketSession.assertRefused() =
        assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "update_required"), withTimeout(WAIT_MS) { closeReason.await() })

    /** A client of this test's server that sends [named] as `Whsp-Client`, or no header for null. */
    private fun ApplicationTestBuilder.namedClient(named: String?): HttpClient = createClient {
        install(ContentNegotiation) { json(whspJson) }
        if (named != null) defaultRequest { header(WhspClient.HEADER, named) }
    }
}
