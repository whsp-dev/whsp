package dev.whsp.server

import dev.whsp.core.DeviceRegistration
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Push through Firebase Cloud Messaging: [account] signs, [projectId] is the Firebase project the app's installations belong to. */
class FcmSettings(val account: ServiceAccount, val projectId: String = account.projectId) {
    override fun toString(): String = "FcmSettings(project $projectId)"
}

/**
 * Wake-ups through the FCM HTTP v1 API (docs/PROTOCOL.md §4, Push), each to a device's Firebase installation id (`fid`; FCM's
 * registration tokens are deprecated). Each is data only, `{"t":"sync"}`: no topic, title or ciphertext.
 * Its Android priority is `HIGH` or `NORMAL` ([WakeUp.high]), its `ttl` the message's remaining lifetime, and its `collapse_key` the
 * same for every wake-up, so the ones a phone hasn't had yet collapse into one. A collapse key is per device, and each device belongs
 * to one account, so that is one per account without telling Google which devices share an account.
 *
 * A `401` gets a new access token and one more try. `404` and `UNREGISTERED` mean the installation is gone; so do `INVALID_ARGUMENT`
 * (the message is always the same, so it's the id that's wrong) and `SENDER_ID_MISMATCH` (an id of another Firebase project). `429`
 * and `5xx` are retried with the `Retry-After` FCM gives.
 */
class FcmSender(private val projectId: String, private val auth: GoogleAuth, private val http: HttpClient) : PushSender {
    override suspend fun send(target: PushTarget, wakeUp: WakeUp): PushResult {
        val body = message(target.pushToken, wakeUp)
        val accessToken = auth.accessToken()
        var response = post(body, accessToken)
        if (response.status == HttpStatusCode.Unauthorized) {
            auth.invalidate(accessToken)
            response = post(body, auth.accessToken())
        }
        return resultOf(response)
    }

    override fun sends(platform: String): Boolean = platform == DeviceRegistration.PLATFORM_ANDROID

    private suspend fun post(body: String, accessToken: String): HttpResponse = http.post(sendUrl(projectId)) {
        header(HttpHeaders.Authorization, "Bearer $accessToken")
        setBody(TextContent(body, ContentType.Application.Json))
    }

    private suspend fun resultOf(response: HttpResponse): PushResult {
        val status = response.status
        if (status.isSuccess()) return PushResult.Sent
        val code = errorCode(response.bodyAsText())
        return when {
            status == HttpStatusCode.NotFound || code in GONE_CODES -> PushResult.Gone
            status == HttpStatusCode.TooManyRequests || status.value >= SERVER_ERRORS -> {
                val seconds = response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
                PushResult.Retry(seconds?.times(MS_PER_SECOND))
            }
            else -> PushResult.Failed("FCM answered HTTP ${status.value}${code?.let { " $it" }.orEmpty()}")
        }
    }

    @Serializable
    private class ErrorBody(val error: Error? = null) {
        @Serializable
        class Error(val status: String? = null, val details: List<Detail> = emptyList())

        @Serializable
        class Detail(@SerialName("errorCode") val errorCode: String? = null)
    }

    companion object {
        /** The URL wake-ups for [projectId] are posted to. */
        fun sendUrl(projectId: String) = "https://fcm.googleapis.com/v1/projects/$projectId/messages:send"

        /** The whole of a wake-up's data: the app syncs when it gets it. */
        const val WAKE_DATA_KEY = "t"
        const val WAKE_DATA_VALUE = "sync"
        const val COLLAPSE_KEY = "sync"

        private val GONE_CODES = setOf("UNREGISTERED", "INVALID_ARGUMENT", "SENDER_ID_MISMATCH")
        private const val SERVER_ERRORS = 500
        private const val MS_PER_SECOND = 1000L
        private const val TIMEOUT_MS = 10_000L

        /** The sender for [settings], over the server's own HTTPS client. */
        fun create(settings: FcmSettings, clock: Clock = Clock.System): FcmSender {
            val http = httpClient { install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS } }
            return FcmSender(settings.projectId, GoogleAuth(settings.account, http, clock), http)
        }

        /** The JSON body that sends [wakeUp] to [pushToken]. */
        fun message(pushToken: String, wakeUp: WakeUp): String = buildJsonObject {
            putJsonObject("message") {
                put("fid", pushToken)
                putJsonObject("data") { put(WAKE_DATA_KEY, WAKE_DATA_VALUE) }
                putJsonObject("android") {
                    put("collapse_key", COLLAPSE_KEY)
                    put("priority", if (wakeUp.high) "HIGH" else "NORMAL")
                    put("ttl", "${wakeUp.ttlSeconds}s")
                }
            }
        }.toString()

        /** FCM's own error code (`UNREGISTERED`), else the status's (`NOT_FOUND`); null when the body says neither. */
        private fun errorCode(body: String): String? {
            val error = try {
                whspJson.decodeFromString<ErrorBody>(body).error
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            return error?.details?.firstNotNullOfOrNull { it.errorCode } ?: error?.status
        }
    }
}
