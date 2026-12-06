package dev.whsp.server

import dev.whsp.core.RelayMessage
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WebPushPayload
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.random.CryptographyRandom
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The web push sender against a stand-in push service, with a browser's subscription made here.

/** A browser's push subscription: the endpoint, and the keys only the browser holds the private half of. */
private class Subscription(val endpoint: String = "https://fcm.googleapis.com/fcm/send/abc123") {
    private val pair = CryptographyProvider.Default.get(ECDH).keyPairGenerator(EC.Curve.P256).generateKeyBlocking()
    val publicKey = pair.publicKey.encodeToByteArrayBlocking(EC.PublicKey.Format.RAW)
    private val privateKey = pair.privateKey.encodeToByteArrayBlocking(EC.PrivateKey.Format.RAW)
    val auth = CryptographyRandom.nextBytes(16)

    val target = PushTarget("install-0001", endpoint, emptySet(), "web", WebPushKeys(base64Url.encode(publicKey), base64Url.encode(auth)))

    /** What the browser reads from [body]. */
    fun open(body: ByteArray): WebPushPayload =
        whspJson.decodeFromString(WebPushPayload.serializer(), webPushDecrypt(body, privateKey, publicKey, auth).decodeToString())
}

/** A push service that answers every push with [status] (and [retryAfter]) and keeps what it got. */
private class FakePushService(private val status: HttpStatusCode = HttpStatusCode.Created, private val retryAfter: String? = null) {
    val requests = mutableListOf<Pair<HttpRequestData, ByteArray>>()
    val database = WhspDatabase.inMemory()
    val vapid = VapidKey.load(database)

    val sender = WebPushSender(
        vapid,
        "mailto:ops@example.com",
        HttpClient(
            MockEngine { request ->
                requests += request to (request.body as OutgoingContent.ByteArrayContent).bytes()
                respond("", status, retryAfter?.let { headersOf(HttpHeaders.RetryAfter, it) } ?: headersOf())
            },
        ),
        MutableClock(),
    )
}

private fun message(ciphertext: String = "sealed") = RelayMessage(id = "msg-1", topicId = "topic-1", ciphertext = ciphertext, createdAtMs = 5, seq = 9)

private fun push(service: FakePushService, subscription: Subscription, wakeUp: WakeUp): PushResult =
    runBlocking { service.sender.send(subscription.target, wakeUp) }.also { service.database.close() }

class WebPushSenderTest {
    @Test
    fun `a push carries the burst's newest message sealed for the subscription alone`() {
        val service = FakePushService()
        val subscription = Subscription()
        assertEquals(PushResult.Sent, push(service, subscription, WakeUp(true, 3_600, count = 3, newest = message())))

        val (request, body) = service.requests.single()
        assertEquals(subscription.endpoint, request.url.toString())
        assertEquals(WebPushSender.BODY_BYTES, body.size)
        assertEquals(WebPushPayload(3, "topic-1", message().copy(seq = null)), subscription.open(body))
        assertEquals("3600", request.headers["TTL"])
        assertEquals("high", request.headers["Urgency"])
        assertEquals("whsp", request.headers["Topic"])
        assertEquals("aes128gcm", request.headers[HttpHeaders.ContentEncoding])
        val authorization = checkNotNull(request.headers[HttpHeaders.Authorization])
        assertTrue(authorization.startsWith("vapid t=") && authorization.endsWith(", k=${service.vapid.publicKeyBase64}"), authorization)
    }

    @Test
    fun `a message too long to fit goes without it and the push is as long`() {
        val service = FakePushService()
        val subscription = Subscription()
        push(service, subscription, WakeUp(false, 60, count = 1, newest = message(ciphertext = "x".repeat(4_000))))
        val (request, body) = service.requests.single()
        assertEquals(WebPushSender.BODY_BYTES, body.size)
        val payload = subscription.open(body)
        assertEquals(1 to "topic-1", payload.messageCount to payload.topicId)
        assertNull(payload.message)
        assertEquals("normal", request.headers["Urgency"])
    }

    @Test
    fun `a gone subscription is gone and a busy push service is retried`() {
        val wakeUp = WakeUp(true, 60, newest = message())
        assertEquals(PushResult.Gone, push(FakePushService(HttpStatusCode.NotFound), Subscription(), wakeUp))
        assertEquals(PushResult.Gone, push(FakePushService(HttpStatusCode.Gone), Subscription(), wakeUp))
        assertEquals(PushResult.Retry(120_000), push(FakePushService(HttpStatusCode.TooManyRequests, "120"), Subscription(), wakeUp))
        assertEquals(PushResult.Retry(null), push(FakePushService(HttpStatusCode.BadGateway), Subscription(), wakeUp))
        assertEquals(PushResult.Failed("the push service answered HTTP 403"), push(FakePushService(HttpStatusCode.Forbidden), Subscription(), wakeUp))
    }
}
