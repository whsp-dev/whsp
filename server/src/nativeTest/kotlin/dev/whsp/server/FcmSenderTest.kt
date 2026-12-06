package dev.whsp.server

import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.RSA
import dev.whyoleg.cryptography.algorithms.SHA256
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

// The FCM HTTP v1 sender against stand-ins for Google's token endpoint and FCM, and the settings that turn it on.

private val pkcs8Pem: String by lazy {
    CryptographyProvider.Default.get(RSA.PKCS1).keyPairGenerator(2048.bits, SHA256).generateKeyBlocking()
        .privateKey.encodeToByteArrayBlocking(RSA.PrivateKey.Format.PEM.Generic).decodeToString()
}

private fun serviceAccount() = ServiceAccount(
    projectId = "acme-push",
    privateKey = pkcs8Pem,
    clientEmail = "sender@acme-push.example.com",
    tokenUri = "https://oauth.example.com/token",
)

/** One FCM request as it arrived: its URL, its access token and its body. */
private class FcmRequest(val url: String, val authorization: String?, val body: String)

/**
 * Google, faked: the token endpoint hands out `token-1`, `token-2`..., and FCM answers each send with the next of [answers] (a
 * status, a body and a `Retry-After`), the last one again once they run out.
 */
private class FakeGoogle(vararg answers: Triple<HttpStatusCode, String, String?>) {
    private val queue = answers.toMutableList()
    var tokensIssued = 0
    val sends = mutableListOf<FcmRequest>()

    val http = HttpClient(
        MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (request.url.host == "oauth.example.com") {
                tokensIssued++
                respond("""{"access_token":"token-$tokensIssued","expires_in":3599}""", HttpStatusCode.OK, json)
            } else {
                val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                sends += FcmRequest(request.url.toString(), request.headers[HttpHeaders.Authorization], body)
                val (status, text, retryAfter) = if (queue.size > 1) queue.removeAt(0) else queue.single()
                val headers = retryAfter?.let { headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.RetryAfter to listOf(it)) }
                respond(text, status, headers ?: json)
            }
        },
    )

    val sender = FcmSender("acme-push", GoogleAuth(serviceAccount(), http, MutableClock()), http)
}

private fun ok() = Triple(HttpStatusCode.OK, """{"name":"projects/acme-push/messages/1"}""", null)

private fun fcmError(status: HttpStatusCode, statusName: String, errorCode: String? = null, retryAfter: String? = null) = Triple(
    status,
    """{"error":{"code":${status.value},"message":"x","status":"$statusName","details":[""" +
        (errorCode?.let { """{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"$it"}""" } ?: "") + "]}}",
    retryAfter,
)

private fun send(google: FakeGoogle, high: Boolean = true): PushResult =
    runBlocking { google.sender.send(PushTarget("install-0001", "push-1", emptySet()), WakeUp(if (high) 3 else 2, 3_600)) }

class FcmSenderTest {
    @Test
    fun `a wake-up is data only with a collapse key priority and ttl`() {
        val google = FakeGoogle(ok())
        assertEquals(PushResult.Sent, send(google))
        assertEquals(PushResult.Sent, send(google, high = false))
        val (first, second) = google.sends
        assertEquals("https://fcm.googleapis.com/v1/projects/acme-push/messages:send", first.url)
        assertEquals("Bearer token-1", first.authorization)
        val expected = """{"message":{"fid":"push-1","data":{"t":"sync"},"android":{"collapse_key":"sync","priority":"HIGH","ttl":"3600s"}}}"""
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(first.body))
        assertEquals(Json.parseToJsonElement(expected.replace("HIGH", "NORMAL")), Json.parseToJsonElement(second.body))
        assertEquals(1, google.tokensIssued)
    }

    @Test
    fun `an unregistered or invalid token is gone`() {
        assertEquals(PushResult.Gone, send(FakeGoogle(fcmError(HttpStatusCode.NotFound, "NOT_FOUND", "UNREGISTERED"))))
        assertEquals(PushResult.Gone, send(FakeGoogle(fcmError(HttpStatusCode.NotFound, "NOT_FOUND"))))
        assertEquals(PushResult.Gone, send(FakeGoogle(fcmError(HttpStatusCode.BadRequest, "INVALID_ARGUMENT", "INVALID_ARGUMENT"))))
        assertEquals(PushResult.Gone, send(FakeGoogle(fcmError(HttpStatusCode.Forbidden, "PERMISSION_DENIED", "SENDER_ID_MISMATCH"))))
    }

    @Test
    fun `busy or failing fcm is retried with its retry-after`() {
        assertEquals(PushResult.Retry(30_000), send(FakeGoogle(fcmError(HttpStatusCode.TooManyRequests, "RESOURCE_EXHAUSTED", "QUOTA_EXCEEDED", "30"))))
        assertEquals(PushResult.Retry(null), send(FakeGoogle(fcmError(HttpStatusCode.ServiceUnavailable, "UNAVAILABLE", "UNAVAILABLE"))))
        assertEquals(PushResult.Retry(null), send(FakeGoogle(Triple(HttpStatusCode.InternalServerError, "not json", null))))
    }

    @Test
    fun `a refusal that isn't the token's fails without deleting it`() {
        val result = send(FakeGoogle(fcmError(HttpStatusCode.Forbidden, "PERMISSION_DENIED")))
        assertEquals(PushResult.Failed("FCM answered HTTP 403 PERMISSION_DENIED"), result)
    }

    @Test
    fun `a 401 gets a new access token and one more try`() {
        val google = FakeGoogle(fcmError(HttpStatusCode.Unauthorized, "UNAUTHENTICATED"), ok())
        assertEquals(PushResult.Sent, send(google))
        assertEquals(listOf("Bearer token-1", "Bearer token-2"), google.sends.map { it.authorization })

        val stillRefused = FakeGoogle(fcmError(HttpStatusCode.Unauthorized, "UNAUTHENTICATED"))
        assertEquals(PushResult.Failed("FCM answered HTTP 401 UNAUTHENTICATED"), send(stillRefused))
        assertEquals(2, stillRefused.sends.size)
    }

    @Test
    fun `push is on only with a readable service account and the project defaults to its own`() = withTempDir("whsp-fcm-") { dir ->
        assertNull(ServerConfig.fcmSettings(null, null))
        assertFailsWith<IllegalArgumentException> { ServerConfig.fcmSettings(null, "acme-push") }
        assertFailsWith<IllegalArgumentException> { ServerConfig.fcmSettings(Path(dir, "missing.json").toString(), null) }

        val file = Path(dir, "sender.json")
        SystemFileSystem.sink(file).buffered().use { it.writeString(whspJson.encodeToString(ServiceAccount.serializer(), serviceAccount())) }
        assertEquals("acme-push", ServerConfig.fcmSettings(file.toString(), null)?.projectId)
        assertEquals("acme-other", ServerConfig.fcmSettings(file.toString(), "acme-other")?.projectId)
    }
}
