package dev.whsp.server

import dev.whsp.core.DeviceRegistration
import dev.whsp.core.RelayMessage
import dev.whsp.core.WebPushPayload
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.isSuccess

/**
 * Wake-ups for browsers through the Web Push protocol (RFC 8030; docs/PROTOCOL.md §4, Push), signed with the server's own [vapid]
 * key, so they need no account with any push service. Each carries a [WebPushPayload] (the burst's count and newest message, still
 * sealed to its topic) encrypted for the subscription alone (RFC 8291) and padded to [BODY_BYTES], so the push service learns
 * neither what it says nor how long it is. A newest message too long to fit goes without it.
 *
 * `Urgency` is `high` for priority 3 and above, `normal` below; `TTL` the remaining lifetime; `Topic` the same for every push, so
 * the ones a browser hasn't had yet replace each other. `404` and `410` mean the subscription is gone; `429` and `5xx` are retried
 * with the `Retry-After` the push service gives.
 */
class WebPushSender(private val vapid: VapidKey, private val contact: String, private val http: HttpClient, private val clock: Clock = Clock.System) :
    PushSender {
    override fun sends(platform: String): Boolean = platform == DeviceRegistration.PLATFORM_WEB

    override suspend fun send(target: PushTarget, wakeUp: WakeUp): PushResult {
        val keys = target.pushKeys ?: return PushResult.Gone
        val newest = checkNotNull(wakeUp.newest) { "a web push needs the burst's newest message" }
        val body = WebPushCrypto.encrypt(
            plaintext = payload(wakeUp.count, newest),
            uaPublic = base64Url.decode(keys.p256dh),
            authSecret = base64Url.decode(keys.auth),
            bodyBytes = BODY_BYTES,
        )
        val response = http.post(target.pushToken) {
            header(HttpHeaders.Authorization, vapid.authorization(target.pushToken, contact, clock.nowMs()))
            header("TTL", wakeUp.ttlSeconds.toString())
            header("Urgency", if (wakeUp.high) "high" else "normal")
            header("Topic", TOPIC)
            header(HttpHeaders.ContentEncoding, "aes128gcm")
            setBody(ByteArrayContent(body, ContentType.Application.OctetStream))
        }
        val status = response.status
        return when {
            status.isSuccess() -> PushResult.Sent
            status == HttpStatusCode.NotFound || status == HttpStatusCode.Gone -> PushResult.Gone
            status == HttpStatusCode.TooManyRequests || status.value >= SERVER_ERRORS -> {
                val seconds = response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
                PushResult.Retry(seconds?.times(MS_PER_SECOND))
            }
            else -> PushResult.Failed("the push service answered HTTP ${status.value}")
        }
    }

    companion object {
        /** Every web push body is this long: the most a push service must take (RFC 8030 says 4096 bytes) as Base64, 4096 characters. */
        const val BODY_BYTES = 3072

        /** The `Topic` of every web push: a browser's undelivered pushes replace each other. */
        const val TOPIC = "whsp"

        private const val SERVER_ERRORS = 500
        private const val MS_PER_SECOND = 1000L
        private const val TIMEOUT_MS = 10_000L

        /** The sender over the server's own HTTPS client, which follows no redirect: it posts only to the endpoints it checked. */
        fun create(vapid: VapidKey, contact: String, clock: Clock = Clock.System): WebPushSender {
            val http = httpClient {
                followRedirects = false
                install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS }
            }
            return WebPushSender(vapid, contact, http, clock)
        }

        /**
         * The JSON a browser gets (and an iPhone, in a smaller body): [count] and the [newest] message's topic, with the message
         * itself when it fits in [bodyBytes].
         */
        fun payload(count: Int, newest: RelayMessage, bodyBytes: Int = BODY_BYTES): ByteArray {
            val full = encode(WebPushPayload(count, newest.topicId, newest.copy(seq = null)))
            return if (full.size <= WebPushCrypto.maxPlaintext(bodyBytes)) full else encode(WebPushPayload(count, newest.topicId))
        }

        private fun encode(payload: WebPushPayload) = whspJson.encodeToString(WebPushPayload.serializer(), payload).encodeToByteArray()
    }
}
