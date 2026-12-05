package dev.whsp.server

import dev.whsp.core.LoginRequest
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The address Ktor's test engine reports for every request. */
private const val TEST_PEER = "localhost"

class RateLimitsTest {
    private suspend fun HttpClient.login(forwardedFor: String? = null): HttpResponse = post("/v1/auth/login") {
        json()
        forwardedFor?.let { header("X-Forwarded-For", it) }
        setBody(LoginRequest("nobody@example.com", "A".repeat(43)))
    }

    @Test
    fun `login past its limit is a 429 with retry-after until the window ends`() {
        val clock = MutableClock()
        withServer(clock = clock) { _, client ->
            repeat(RateLimit.LOGIN.requests) { client.login().assertError(HttpStatusCode.Unauthorized, "invalid_credentials") }
            val limited = client.login()
            limited.assertError(HttpStatusCode.TooManyRequests, "rate_limited")
            assertEquals("60", limited.headers[HttpHeaders.RetryAfter])

            clock.now += 45_000
            assertEquals("15", client.login().headers[HttpHeaders.RetryAfter])
            clock.now += 15_000
            client.login().assertError(HttpStatusCode.Unauthorized, "invalid_credentials")
        }
    }

    @Test
    fun `forwarded addresses count apart only behind a trusted proxy`() {
        withServer(ServerConfig(trustedProxies = listOf(TEST_PEER))) { _, client ->
            repeat(RateLimit.LOGIN.requests) { client.login(forwardedFor = "192.0.2.1") }
            client.login(forwardedFor = "192.0.2.1").assertError(HttpStatusCode.TooManyRequests, "rate_limited")
            client.login(forwardedFor = "192.0.2.2").assertError(HttpStatusCode.Unauthorized, "invalid_credentials")
            // A client can't pick its own address by writing one further left: the proxy appends the one it saw.
            client.login(forwardedFor = "198.51.100.7, 192.0.2.1").assertError(HttpStatusCode.TooManyRequests, "rate_limited")
        }
        withServer { _, client ->
            repeat(RateLimit.LOGIN.requests) { client.login(forwardedFor = "192.0.2.1") }
            client.login(forwardedFor = "192.0.2.2").assertError(HttpStatusCode.TooManyRequests, "rate_limited")
        }
    }

    @Test
    fun `publish has its own limit`() = withServer { _, client ->
        val kp = WhspCrypto.generateTopicKeyPair()
        val envelope = PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, dev.whsp.core.NotificationPayload(body = "hi")))
        repeat(RateLimit.LOGIN.requests) { client.login() }
        repeat(RateLimit.PUBLISH.requests) {
            val resp = client.post("/v1/topics/${kp.topicId}") {
                json()
                setBody(envelope)
            }
            assertEquals(HttpStatusCode.Accepted, resp.status)
        }
        client.post("/v1/topics/${kp.topicId}") {
            json()
            setBody(envelope)
        }.assertError(HttpStatusCode.TooManyRequests, "rate_limited")
    }

    @Test
    fun `the client behind a trusted proxy is the rightmost untrusted forwarded address`() {
        val proxies = TrustedProxies(listOf("10.0.0.0/8", "2001:db8::10"))
        assertEquals("203.0.113.9", proxies.clientOf("203.0.113.9", emptyList(), listOf("192.0.2.1")))
        assertEquals("192.0.2.1", proxies.clientOf("10.1.2.3", emptyList(), listOf("198.51.100.7, 192.0.2.1, 10.0.0.2")))
        assertEquals("192.0.2.1", proxies.clientOf("10.1.2.3", emptyList(), listOf("198.51.100.7", "192.0.2.1:5000")))
        assertEquals(
            "2001:db8::1",
            proxies.clientOf("2001:db8::10", listOf("for=192.0.2.60;proto=http, for=\"[2001:db8::1]:4711\""), listOf("192.0.2.99")),
        )
        assertEquals("10.0.0.1", proxies.clientOf("10.1.2.3", emptyList(), listOf("10.0.0.1, 10.0.0.2")))
        assertEquals("10.1.2.3", proxies.clientOf("10.1.2.3", emptyList(), emptyList()))
    }

    @Test
    fun `trusted proxy settings take addresses and ipv4 ranges only`() {
        for (good in listOf("127.0.0.1", "10.0.0.0/8", "0.0.0.0/0", "::1", "2001:db8::10")) assertTrue(TrustedProxies.isValidEntry(good), good)
        for (bad in listOf("localhost", "10.0.0.0/33", "256.1.1.1", "10.0.0/8", "proxy.example.com")) assertTrue(!TrustedProxies.isValidEntry(bad), bad)
    }

    @Test
    fun `the limiter keeps a bounded number of windows and drops ended ones`() = runTest {
        val clock = MutableClock()
        val limiter = RateLimiter(clock, maxEntries = 3)
        for (i in 1..10) limiter.check(RateLimit.LOGIN, "192.0.2.$i")
        assertEquals(3, limiter.size())
        clock.now += RateLimit.LOGIN.windowMs
        limiter.reap()
        assertEquals(0, limiter.size())
    }
}
