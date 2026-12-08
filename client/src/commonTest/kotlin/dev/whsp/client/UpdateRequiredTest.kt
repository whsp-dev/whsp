package dev.whsp.client

import dev.whsp.core.ClientPlatform
import dev.whsp.core.WhspClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** A client too old for the server: the header that names it, and the refusal that says so (docs/PROTOCOL.md §3). */
class UpdateRequiredTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun `every request names the client and its version`() = runTest {
        val sent = mutableListOf<String?>()
        val engine = MockEngine { request ->
            sent += request.headers[WhspClient.HEADER]
            respond("""{"version":1}""", HttpStatusCode.OK, json)
        }
        HttpClient(engine) { configureWhsp(WhspClient(ClientPlatform.ANDROID, "1.3.0")) }.use { http ->
            AccountClient(http, ServerUrl.parse("https://relay.example.com")).config()
        }
        assertEquals(listOf<String?>("android/1.3.0"), sent)
    }

    @Test
    fun `a 426 update_required is its own refusal with the version it needs`() = runTest {
        val body = """{"error":"update_required","message":"Update to 1.3.0 or later","platform":"cli","min_version":"1.3.0"}"""
        val engine = MockEngine { respond(body, HttpStatusCode(426, "Upgrade Required"), json) }
        val refused = HttpClient(engine) { configureWhsp(TEST_CLIENT) }.use { http ->
            assertFailsWith<UpdateRequired> { AccountClient(http, ServerUrl.parse("https://relay.example.com")).vault("whsp_tok_x") }
        }
        assertEquals(
            listOf(426, ErrorCode.UPDATE_REQUIRED, "cli", "1.3.0", "https://relay.example.com"),
            listOf(refused.status, refused.code, refused.platform, refused.minVersion, refused.server),
        )
        assertEquals("Update to 1.3.0 or later", refused.message)
        assertIs<ServerRefusal>(refused, "code that handles every refusal handles this one")
    }

    @Test
    fun `a socket closed with update_required is the same refusal`() {
        val refused = assertIs<UpdateRequired>(socketRefusal(ErrorCode.UPDATE_REQUIRED, ServerUrl.parse("https://relay.example.com")))
        assertEquals(426, refused.status)
        assertEquals(null to "https://relay.example.com", refused.minVersion to refused.server)
    }
}
