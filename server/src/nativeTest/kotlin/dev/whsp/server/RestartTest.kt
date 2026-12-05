package dev.whsp.server

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

class RestartTest {
    @Test
    fun `a server stopped with live connections restarts at once on the same port`() = runBlocking {
        val database = WhspDatabase.inMemory()
        val client = HttpClient { install(WebSockets) }
        try {
            val first = whspServer(WhspServices(ServerConfig(port = 0), database))
            first.startSuspend(wait = false)
            val port = first.engine.resolvedConnectors().first().port
            // A live socket the stop cuts, and a request the server closes once answered: the end that closes first keeps the
            // connection in TIME_WAIT, here on the server's port.
            val socket = client.webSocketSession("ws://127.0.0.1:$port/v1/account/ws")
            val closed = client.get("http://127.0.0.1:$port/health") { header(HttpHeaders.Connection, "close") }
            assertEquals(HttpStatusCode.OK, closed.status)
            first.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1000)
            withTimeout(5_000) { socket.closeReason.await() }

            val second = whspServer(WhspServices(ServerConfig(port = port), database))
            second.startSuspend(wait = false)
            try {
                assertEquals(HttpStatusCode.OK, client.get("http://127.0.0.1:$port/health").status)
            } finally {
                second.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1000)
            }
        } finally {
            client.close()
            database.close()
        }
    }
}
