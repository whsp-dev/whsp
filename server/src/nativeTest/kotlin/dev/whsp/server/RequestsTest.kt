package dev.whsp.server

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import dev.whsp.core.RelayError
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

private class Collector : LogWriter() {
    val lines = mutableListOf<String>()

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        lines += "$severity [$tag] $message"
    }
}

class RequestsTest {
    @Test
    fun `every response carries a request id and a plain one sent in is kept`() = withServer { _, client ->
        val fresh = client.get("/health").headers[REQUEST_ID_HEADER]
        assertNotNull(fresh)
        assertNotEquals(fresh, client.get("/health").headers[REQUEST_ID_HEADER])

        assertEquals("proxy-1.abc_2", client.get("/health") { header(REQUEST_ID_HEADER, "proxy-1.abc_2") }.headers[REQUEST_ID_HEADER])
        for (odd in listOf("has space", "a".repeat(65), "slash/colon:")) {
            val id = client.get("/health") { header(REQUEST_ID_HEADER, odd) }.headers[REQUEST_ID_HEADER]
            assertNotNull(id)
            assertNotEquals(odd, id)
        }
        assertNotNull(client.get("/v1/nothing-here").headers[REQUEST_ID_HEADER])
    }

    @Test
    fun `every response says the server's time by its own clock`() = withServer(clock = MutableClock(1_800_000_000_999L)) { _, client ->
        // 2027-01-15T08:00:00.999Z, to the second as HTTP dates go.
        assertEquals(listOf("Fri, 15 Jan 2027 08:00:00 GMT"), client.get("/health").headers.getAll(HttpHeaders.Date))
        assertEquals("Fri, 15 Jan 2027 08:00:00 GMT", client.get("/v1/nothing-here").headers[HttpHeaders.Date])
    }

    @Test
    fun `a 500 quotes the request id and logs only its class and the id`() {
        val collector = Collector()
        Logger.setLogWriters(collector)
        val database = WhspDatabase.inMemory()
        try {
            testApplication {
                application {
                    whspModule(WhspServices(ServerConfig(), database))
                    routing { get("/boom") { error("token whsp_tok_secret for alice@example.com") } }
                }
                val client = createClient { install(ContentNegotiation) { json(whspJson) } }
                val resp = client.get("/boom?key=whsp_sec_hidden") { header(REQUEST_ID_HEADER, "req-42") }
                resp.assertError(HttpStatusCode.InternalServerError, "server_error")
                assertContains(resp.body<RelayError>().message, "req-42")
            }
        } finally {
            database.close()
            Logger.setLogWriters(LineLogWriter())
        }
        val logged = collector.lines.joinToString("\n")
        assertContains(logged, "IllegalStateException")
        assertContains(logged, "request=req-42")
        for (secret in listOf("whsp_tok_secret", "alice@example.com", "whsp_sec_hidden", "/boom")) assertFalse(secret in logged, logged)
    }

    @Test
    fun `a wrong method on a known path is a 405 that names the methods it takes`() = withServer { _, client ->
        val put = client.put("/v1/config")
        put.assertError(HttpStatusCode.MethodNotAllowed, "method_not_allowed")
        assertEquals("GET", put.headers[HttpHeaders.Allow])

        assertEquals("GET, PUT", client.delete("/v1/account/vault").headers[HttpHeaders.Allow])
        assertEquals("GET", client.post("/v1/auth/device/poll").headers[HttpHeaders.Allow])
        val topic = "A".repeat(43)
        assertEquals("POST", client.get("/v1/topics/$topic").headers[HttpHeaders.Allow])
    }
}
