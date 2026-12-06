package dev.whsp.server

import dev.whsp.core.DeviceRegistration
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDSA
import dev.whyoleg.cryptography.algorithms.SHA256
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Push to iPhones through Apple's push service (APNs): [keyPem] is the team's APNs key (the `.p8` file's text), [keyId] that key's
 * id, [teamId] the Apple developer team and [topic] the app's bundle id. Never logged: [toString] names only the topic.
 */
class ApnsSettings(val keyPem: String, val keyId: String, val teamId: String, val topic: String) {
    init {
        require(APPLE_ID.matches(keyId)) { "WHSP_APNS_KEY_ID must be the key's id: 10 letters and digits" }
        require(APPLE_ID.matches(teamId)) { "WHSP_APNS_TEAM_ID must be the team's id: 10 letters and digits" }
        require(BUNDLE_ID.matches(topic)) { "WHSP_APNS_TOPIC must be the app's bundle id (like dev.whsp.app)" }
    }

    override fun toString(): String = "ApnsSettings(topic $topic)"

    private companion object {
        val APPLE_ID = Regex("^[A-Z0-9]{10}$")
        val BUNDLE_ID = Regex("^[A-Za-z0-9.-]{1,255}$")
    }
}

/**
 * The token every request to APNs carries: a JWT signed ES256 with the team's key, naming the key (`kid`), the team (`iss`) and
 * when it was made (`iat`). Apple takes one for an hour and refuses a server that makes them more often than every 20 minutes, so
 * one is kept for [REMAKE_AFTER_MS] and made again after. One at a time: callers that arrive while one is made wait for it.
 */
class ApnsProviderToken(private val settings: ApnsSettings, private val clock: Clock = Clock.System) {
    private val signer = try {
        CryptographyProvider.Default.get(ECDSA).privateKeyDecoder(EC.Curve.P256)
            .decodeFromByteArrayBlocking(EC.PrivateKey.Format.PEM, settings.keyPem.encodeToByteArray())
            .signatureGenerator(SHA256, ECDSA.SignatureFormat.RAW)
    } catch (
        // Each provider (CryptoKit, OpenSSL) throws its own type for a key it can't read; the message must not quote it.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        throw IllegalArgumentException("WHSP_APNS_KEY is not a P-256 private key in PKCS#8 PEM, as Apple's .p8 is (${e::class.simpleName})")
    }
    private val mutex = Mutex()
    private var kept: String? = null
    private var madeAtMs = 0L

    /** The token to send now. */
    suspend fun current(): String = mutex.withLock {
        // A clock set back since leaves a token from the future, which Apple refuses: that one is made again too.
        kept?.takeIf { clock.nowMs() - madeAtMs in 0 until REMAKE_AFTER_MS } ?: make()
    }

    /**
     * The token to try again with after APNs called [refused] expired: a new one, or the one made since by another caller. Null
     * when [refused] is younger than Apple lets a token be replaced ([MIN_AGE_MS]): making another wouldn't help (the clock is
     * wrong, not the token) and would get the server refused for making too many.
     */
    suspend fun replacing(refused: String): String? = mutex.withLock {
        val now = kept
        when {
            now != null && now != refused -> now
            now != null && clock.nowMs() - madeAtMs in 0 until MIN_AGE_MS -> null
            else -> make()
        }
    }

    private fun make(): String {
        val nowMs = clock.nowMs()
        val header = buildJsonObject {
            put("alg", "ES256")
            put("kid", settings.keyId)
        }
        val claims = buildJsonObject {
            put("iss", settings.teamId)
            put("iat", nowMs / MS_PER_SECOND)
        }
        return es256Jwt(header.toString(), claims.toString(), signer).also {
            kept = it
            madeAtMs = nowMs
        }
    }

    companion object {
        /** A token is made again after 50 minutes: Apple refuses one older than 60. */
        const val REMAKE_AFTER_MS = 50 * 60_000L

        /** Apple refuses a server that makes tokens more often than every 20 minutes (`TooManyProviderTokenUpdates`). */
        const val MIN_AGE_MS = 20 * 60_000L
        private const val MS_PER_SECOND = 1000L
    }
}

/**
 * Wake-ups for iPhones through the APNs provider API over HTTP/2 (docs/PROTOCOL.md §4, Push), each to a device's token at the
 * service its build belongs to ([PushTarget.apnsEnvironment]). iOS shows an alert push whatever the app does, so unlike a phone's
 * through FCM this one isn't empty: it is a visible alert with a placeholder for a title (`loc-key`, which the app's own strings
 * translate), `mutable-content` so the app's notification extension gets it first, and `whsp`: what a browser's push carries (the
 * burst's count and newest message, still sealed to its topic), encrypted for this phone's push keys alone (RFC 8291) and padded
 * to [BLOB_BYTES]. The extension opens it on the phone and replaces the placeholder. Apple learns a coarse priority and nothing
 * of what the push says or how long it is. A newest message too long to fit goes without it.
 *
 * `interruption-level` is `passive` for priority 1, `active` for 2 and 3, `time-sensitive` for 4 and 5, with the default sound
 * from 3 up; `apns-priority` is `10` from 3 up and `5` below; `apns-expiration` is when the wake-up stops being worth delivering.
 * There is no `apns-collapse-id`: it would replace a notification already showing on the phone.
 *
 * `410`, and `400` with `BadDeviceToken` or `DeviceTokenNotForTopic`, mean the token is gone. `403 ExpiredProviderToken` gets a
 * new provider token and one more try. `429` and `5xx` are retried with the `Retry-After` APNs gives.
 */
class ApnsSender(
    private val topic: String,
    private val providerToken: ApnsProviderToken,
    private val http: HttpClient,
    private val clock: Clock = Clock.System,
    private val productionUrl: String = PRODUCTION_URL,
    private val developmentUrl: String = DEVELOPMENT_URL,
) : PushSender {
    override fun sends(platform: String): Boolean = platform == DeviceRegistration.PLATFORM_IOS

    override suspend fun send(target: PushTarget, wakeUp: WakeUp): PushResult {
        val keys = target.pushKeys
        val baseUrl = when (target.apnsEnvironment) {
            DeviceRegistration.APNS_PRODUCTION -> productionUrl
            DeviceRegistration.APNS_DEVELOPMENT -> developmentUrl
            else -> null
        }
        // No registration leaves an iPhone without them; a row that lacks them can never be woken.
        if (keys == null || baseUrl == null) return PushResult.Gone
        val newest = checkNotNull(wakeUp.newest) { "a push to an iPhone needs the burst's newest message" }
        val sealed = WebPushCrypto.encrypt(
            plaintext = WebPushSender.payload(wakeUp.count, newest, BLOB_BYTES),
            uaPublic = base64Url.decode(keys.p256dh),
            authSecret = base64Url.decode(keys.auth),
            bodyBytes = BLOB_BYTES,
        )
        val request = Request(
            url = "$baseUrl/3/device/${target.pushToken}",
            priority = if (wakeUp.high) PRIORITY_NOW else PRIORITY_SAVING_POWER,
            expiration = clock.nowMs() / MS_PER_SECOND + wakeUp.ttlSeconds.coerceAtMost(MAX_TTL_SECONDS),
            body = body(wakeUp.priority, base64Url.encode(sealed)),
        )
        val token = providerToken.current()
        var answer = post(request, token)
        if (answer.expiredProviderToken) providerToken.replacing(token)?.let { answer = post(request, it) }
        return answer.result()
    }

    /**
     * Asks APNs (production) to push to a device token of zeros, which no phone has: null when it refuses only the device token, so
     * the provider token is one it takes; otherwise what it said, which names no key or token.
     */
    suspend fun check(): String? {
        val request = Request("$productionUrl/3/device/${"0".repeat(CHECK_TOKEN_CHARS)}", PRIORITY_SAVING_POWER, expiration = 0, body = body(1, ""))
        val answer = post(request, providerToken.current())
        return if (answer.status == HttpStatusCode.BadRequest && answer.reason == BAD_DEVICE_TOKEN) null else answer.said()
    }

    private class Request(val url: String, val priority: Int, val expiration: Long, val body: String)

    /** What APNs answered: its status, the `reason` of a refusal (Apple's own word for it, or none) and its `Retry-After`. */
    private class Answer(val status: HttpStatusCode, val reason: String?, val retryAfterMs: Long?) {
        val expiredProviderToken get() = status == HttpStatusCode.Forbidden && reason == EXPIRED_PROVIDER_TOKEN

        fun said() = "APNs answered HTTP ${status.value}${reason?.let { " $it" }.orEmpty()}"

        fun result(): PushResult = when {
            status.isSuccess() -> PushResult.Sent
            status == HttpStatusCode.Gone || (status == HttpStatusCode.BadRequest && reason in GONE_REASONS) -> PushResult.Gone
            status == HttpStatusCode.TooManyRequests || status.value >= SERVER_ERRORS -> PushResult.Retry(retryAfterMs)
            else -> PushResult.Failed(said())
        }
    }

    private suspend fun post(request: Request, token: String): Answer {
        val response = http.post(request.url) {
            header(HttpHeaders.Authorization, "bearer $token")
            header("apns-topic", topic)
            header("apns-push-type", "alert")
            header("apns-priority", request.priority.toString())
            header("apns-expiration", request.expiration.toString())
            setBody(TextContent(request.body, ContentType.Application.Json))
        }
        val status = response.status
        val seconds = response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        return Answer(status, if (status.isSuccess()) null else reasonIn(response.bodyAsText()), seconds?.times(MS_PER_SECOND))
    }

    @Serializable
    private class ErrorBody(val reason: String? = null)

    companion object {
        /** Apple's push service for App Store and TestFlight builds, and the one for builds signed for development. */
        const val PRODUCTION_URL = "https://api.push.apple.com"
        const val DEVELOPMENT_URL = "https://api.sandbox.push.apple.com"

        /** The most APNs takes in one notification's JSON. */
        const val MAX_BODY_BYTES = 4096

        /**
         * Every `whsp` blob is this long before Base64, [BLOB_CHARS] after: the longest for which the whole body, at its longest
         * (`time-sensitive` with a sound), is [MAX_BODY_BYTES].
         */
        const val BLOB_BYTES = 2971
        const val BLOB_CHARS = 3962

        /** The alert's `loc-key`: the app's string for a push its extension couldn't open ("New message"). */
        const val PLACEHOLDER_KEY = "push_placeholder"

        /** APNs keeps a notification for a phone that is off at most 30 days. */
        const val MAX_TTL_SECONDS = 30L * 24 * 60 * 60

        private const val PRIORITY_NOW = 10
        private const val PRIORITY_SAVING_POWER = 5
        private const val TIME_SENSITIVE_PRIORITY = 4
        private const val BAD_DEVICE_TOKEN = "BadDeviceToken"
        private const val EXPIRED_PROVIDER_TOKEN = "ExpiredProviderToken"

        /** A token that isn't a phone's, or isn't for this app or this service: no retry fixes it. */
        private val GONE_REASONS = setOf(BAD_DEVICE_TOKEN, "DeviceTokenNotForTopic")
        private const val MAX_REASON_CHARS = 64
        private const val CHECK_TOKEN_CHARS = 64
        private const val SERVER_ERRORS = 500
        private const val MS_PER_SECOND = 1000L
        private const val TIMEOUT_MS = 10_000L

        /** The sender for [settings], over the server's own HTTPS client: both of its engines speak HTTP/2, all APNs takes. */
        fun create(settings: ApnsSettings, clock: Clock = Clock.System): ApnsSender {
            val http = httpClient { install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS } }
            return ApnsSender(settings.topic, ApnsProviderToken(settings, clock), http, clock)
        }

        /** How far a message of [priority] may interrupt: iOS's interruption levels. */
        fun interruptionLevel(priority: Int): String = when {
            priority >= TIME_SENSITIVE_PRIORITY -> "time-sensitive"
            priority >= 2 -> "active"
            else -> "passive"
        }

        /** The JSON APNs gets for a wake-up of [priority] carrying [blob], the sealed payload as Base64URL. */
        fun body(priority: Int, blob: String): String = buildJsonObject {
            putJsonObject("aps") {
                putJsonObject("alert") { put("loc-key", PLACEHOLDER_KEY) }
                put("mutable-content", 1)
                put("interruption-level", interruptionLevel(priority))
                if (priority >= PushDispatcher.HIGH_PRIORITY) put("sound", "default")
            }
            put("whsp", blob)
        }.toString()

        /** The `reason` of a refusal when it reads as one of Apple's (letters only), so nothing else it might hold reaches a log. */
        private fun reasonIn(body: String): String? {
            val reason = try {
                whspJson.decodeFromString<ErrorBody>(body).reason
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            return reason?.takeIf { it.length in 1..MAX_REASON_CHARS && it.all { c -> c in 'A'..'Z' || c in 'a'..'z' } }
        }
    }
}
