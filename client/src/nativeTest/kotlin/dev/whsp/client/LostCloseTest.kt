package dev.whsp.client

import dev.whsp.core.SyncPage
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocketRaw
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Runs [block] against a stand-in server whose account socket drops each connection without a close frame once the client has
 * subscribed, as a lost close frame looks to the client, and whose sync route answers [syncStatus] with [syncBody].
 */
private fun withDroppingServer(syncStatus: HttpStatusCode, syncBody: String, block: suspend (AccountClient) -> Unit) = runBlocking {
    val engine = embeddedServer(
        CIO,
        configure = {
            connector {
                host = "127.0.0.1"
                port = 0
            }
        },
    ) {
        install(WebSockets)
        routing {
            // A raw session sends no close frame of its own: the handler returning hangs up the connection.
            webSocketRaw("/v1/account/ws") { incoming.receive() }
            get("/v1/account/sync") { call.respondText(syncBody, ContentType.Application.Json, syncStatus) }
        }
    }
    val http = whspHttpClient(TEST_CLIENT)
    try {
        engine.startSuspend(wait = false)
        val port = engine.engine.resolvedConnectors().first().port
        block(AccountClient(http, ServerUrl.parse("http://127.0.0.1:$port")))
    } finally {
        http.close()
        engine.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1000)
    }
}

/** A connection that ends without its close frame is asked about over HTTP, so a refusal still comes out as one. */
class LostCloseTest {
    @Test
    fun `a dropped connection whose cursor expired is refused as cursor_expired`() = withDroppingServer(
        HttpStatusCode.Gone,
        """{"error":"cursor_expired","message":"This cursor is too old"}""",
    ) { account ->
        val refused = assertFailsWith<ServerRefusal> { withTimeout(WAIT_MS) { account.follow("whsp_tok_x", since = 5).toList() } }
        assertEquals(410 to ErrorCode.CURSOR_EXPIRED, refused.status to refused.code)
    }

    @Test
    fun `a dropped connection whose token was revoked is refused as invalid_token`() = withDroppingServer(
        HttpStatusCode.Unauthorized,
        """{"error":"invalid_token","message":"Missing or invalid session token"}""",
    ) { account ->
        val refused = assertFailsWith<ServerRefusal> { withTimeout(WAIT_MS) { account.follow("whsp_tok_x", since = 0).toList() } }
        assertEquals(401 to ErrorCode.INVALID_TOKEN, refused.status to refused.code)
    }

    @Test
    fun `a dropped connection the server still serves is a drop to reconnect from`() = withDroppingServer(
        HttpStatusCode.OK,
        whspJson.encodeToString(SyncPage(emptyList(), cursor = 5, more = false)),
    ) { account ->
        assertFailsWith<Unreachable> { withTimeout(WAIT_MS) { account.follow("whsp_tok_x", since = 5).toList() } }
    }
}
