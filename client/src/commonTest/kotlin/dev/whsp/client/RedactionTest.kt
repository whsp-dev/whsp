package dev.whsp.client

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import dev.whsp.core.LoginRequest
import dev.whsp.core.WhspAccountCrypto
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RedactionTest {
    @Test
    fun `whsp keys and tokens keep their prefix and lose the rest`() {
        assertEquals("sent whsp_tok_[redacted] and whsp_sec_[redacted]", redact("sent whsp_tok_AbC123-_xyz and whsp_sec_q9Zx"))
    }

    @Test
    fun `an email and a bearer token are redacted`() {
        assertEquals("[redacted] sent Authorization: Bearer [redacted]", redact("ada@example.com sent Authorization: Bearer abc.def"))
    }

    @Test
    fun `a url keeps its host and loses its query user info and ids`() {
        val line = "Request timeout has expired [url=https://user:pw@relay.example.com:8443/v1/auth/device/poll?pairing_id=p1&code=WXYZ-1234]"
        assertEquals("Request timeout has expired [url=https://relay.example.com:8443/v1/auth/device/poll]", redact(line))
        assertEquals("GET http://192.168.1.20:8080/v1/topics/$REDACTED/messages", redact("GET http://192.168.1.20:8080/v1/topics/$TOPIC_ID/messages"))
    }

    @Test
    fun `long random runs go and words stay`() {
        assertEquals("key $REDACTED in SocketTimeoutException end-to-end-encrypted", redact("key $TOPIC_ID in SocketTimeoutException end-to-end-encrypted"))
    }

    @Test
    fun `a redacted exception keeps each class and drops what a parse error quotes`() {
        val error = Unreachable("https://relay.example.com", "boom", SerializationException("JSON input: {\"title\":\"Dinner at eight\"}"))
        val chain = describe(error)
        assertEquals("dev.whsp.client.Unreachable: can't reach https://relay.example.com: boom ← kotlinx.serialization.SerializationException", chain)
    }

    @Test
    fun `a failed login logs which request failed and why with no auth key and no email`() = runTest {
        val email = "ada@example.com"
        val authKey = WhspAccountCrypto.deriveMasterKeys(email, "correct horse battery staple", iterations = 1_000).authKey
        // The worst an engine could do: quote the whole request in its message.
        val engine = MockEngine { request -> throw EngineFailure("failed ${request.url} with {\"email\":\"$email\",\"auth_key\":\"$authKey\"}") }
        val lines = mutableListOf<String>()
        WhspLog.start(Severity.Debug, Capture(lines))
        try {
            HttpClient(engine) { configureWhsp(TEST_CLIENT) }.use { http ->
                assertFailsWith<Unreachable> { AccountClient(http, ServerUrl.parse("https://relay.example.com")).logIn(LoginRequest(email, authKey)) }
            }
        } finally {
            WhspLog.stop()
        }
        val log = lines.joinToString("\n")
        assertTrue("POST /v1/auth/login failed" in log, log)
        assertTrue("EngineFailure" in log, log)
        assertFalse(email in log, log)
        assertFalse(authKey in log, log)
        assertFalse("ada" in log, log)
    }

    private class EngineFailure(message: String) : Exception(message)

    /** Each line as a writer gets it: its message, then each throwable of the chain. */
    private class Capture(private val lines: MutableList<String>) : LogWriter() {
        override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
            lines += (listOf("[$tag] $message") + generateSequence(throwable) { it.cause }.map { it.toString() }).joinToString(" ← ")
        }
    }

    private companion object {
        const val TOPIC_ID = "3fa1c9d27be04e6a9c1d2f3b4a5c6d7e"
    }
}
