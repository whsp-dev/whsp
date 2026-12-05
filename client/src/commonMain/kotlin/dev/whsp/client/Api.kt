package dev.whsp.client

import dev.whsp.core.RelayError
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlin.coroutines.cancellation.CancellationException

/** How the client reads and writes the wire's JSON: fields a newer server adds are skipped. */
internal val whspJson = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = true
}

/** Often enough that a dead connection is noticed, and kept open through proxies that drop idle ones. */
private const val PING_INTERVAL_MS = 30_000L

internal const val REQUEST_TIMEOUT_MS = 30_000L

/** Why a connection ended when it ended without a close frame: if the server sent one, it never arrived. */
internal const val CLOSED_WITHOUT_REASON = "the connection closed without saying why"

/** What a whsp HTTP client needs: WebSockets with keep-alive pings, timeouts set per request, and refusals read, not thrown. */
fun HttpClientConfig<*>.configureWhsp() {
    install(HttpTimeout)
    install(WebSockets) { pingIntervalMillis = PING_INTERVAL_MS }
    expectSuccess = false
}

/** An HTTP client on this platform's engine (OkHttp on Android, Darwin on Apple, curl on Linux), set up by [configureWhsp]. */
expect fun whspHttpClient(): HttpClient

/** A server's answer to one request, read whole. */
internal class Answer(val status: HttpStatusCode, val body: String, val retryAfter: String? = null)

/** Requests to one whsp server: a failed connection becomes [Unreachable], a refusal [ServerRefusal], an answer decodes as JSON. */
internal class Api(private val http: HttpClient, private val server: ServerUrl) {
    fun url(path: String) = server.http + path

    suspend fun send(request: suspend HttpClient.() -> HttpResponse): Answer = call {
        val response = http.request()
        Answer(response.status, response.bodyAsText(), response.headers[HttpHeaders.RetryAfter])
    }

    suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        // Cancelled here, it's the caller's, and goes on. Otherwise the engine cancelled its own connection: Darwin does when a
        // socket drops before its close frame is read, and to the caller that's a dropped connection, not a cancellation.
        currentCoroutineContext().ensureActive()
        throw Unreachable(server.http, CLOSED_WITHOUT_REASON, e)
    } catch (
        // Each engine (Darwin, curl, OkHttp, the test engine) throws its own types for a refused connection, a timeout or a broken
        // TLS handshake; to the person using the client they are all one thing.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        throw Unreachable(server.http, networkReason(e)?.lines()?.first() ?: e::class.simpleName ?: "unknown error", e)
    }

    /** Throws the refusal when [answer] is one. */
    fun check(answer: Answer) {
        if (!answer.status.isSuccess()) throw refusal(answer.status.value, answer.body, answer.retryAfter)
    }

    inline fun <reified T> decode(answer: Answer): T = decode(answer, serializer<T>())

    fun <T> decode(answer: Answer, deserializer: DeserializationStrategy<T>): T = decode(answer) { whspJson.decodeFromString(deserializer, it) }

    /** [answer] read by [read] once it's checked; a body [read] can't make sense of means what answered isn't a whsp server. */
    fun <T> decode(answer: Answer, read: (String) -> T): T {
        check(answer)
        return try {
            read(answer.body)
        } catch (e: IllegalArgumentException) {
            // SerializationException is one too.
            throw notWhsp(e::class.simpleName)
        }
    }

    fun notWhsp(why: String?) = Unreachable(server.http, "the answer isn't a whsp server's ($why)")

    private fun refusal(status: Int, body: String, retryAfter: String?): ServerRefusal {
        val error = try {
            whspJson.decodeFromString<RelayError>(body)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        // The whsp server sends whole seconds; an HTTP date, which it never sends, is left out.
        val seconds = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        return ServerRefusal(status, error?.error, error?.message ?: "the server answered HTTP $status", seconds)
    }
}

internal fun HttpRequestBuilder.bearer(token: String) {
    timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
    header(HttpHeaders.Authorization, "Bearer $token")
}

internal fun HttpRequestBuilder.json(body: String) {
    timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
    setBody(TextContent(body, ContentType.Application.Json))
}

internal fun HttpRequestBuilder.timed() {
    timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
}
