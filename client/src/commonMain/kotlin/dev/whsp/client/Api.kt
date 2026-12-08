package dev.whsp.client

import dev.whsp.core.RelayError
import dev.whsp.core.WhspClient
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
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
import io.ktor.http.encodedPath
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

/**
 * What a whsp HTTP client needs: [client] named on every request and WebSocket handshake (`Whsp-Client`, docs/PROTOCOL.md §3), so
 * a server with a minimum for its platform can say it's too old; WebSockets with keep-alive pings, timeouts set per request,
 * refusals read, not thrown, and each request that fails or is refused logged ([RequestLogging]).
 */
fun HttpClientConfig<*>.configureWhsp(client: WhspClient) {
    install(HttpTimeout)
    install(WebSockets) { pingIntervalMillis = PING_INTERVAL_MS }
    install(clientHeader(client))
    install(RequestLogging)
    expectSuccess = false
}

private fun clientHeader(client: WhspClient) = createClientPlugin("WhspClientHeader") {
    onRequest { request, _ -> request.headers[WhspClient.HEADER] = client.header }
}

private val apiLog = WhspLog.logger(LogTag.API)

/**
 * Logs a request that failed on the way (Info: what failed, by method and path, and why, with its causes) and one the server refused
 * (Debug: its status). The catch site decides what the failure means and logs that; this says which request it was. The path's ids
 * are left out; the query string, which can carry a pairing code, never comes in.
 */
internal val RequestLogging = createClientPlugin("WhspRequestLogging") {
    on(Send) { request ->
        val what = "${request.method.value} ${pathShape(request.url.encodedPath)}"
        val call = try {
            proceed(request)
        } catch (e: CancellationException) {
            // The caller's to handle: Api.call says when it's an engine's own drop.
            throw e
        } catch (
            // Logged and thrown on unchanged, whatever the engine threw.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            apiLog.i(e) { "$what failed" }
            throw e
        }
        if (!call.response.status.isSuccess() && call.response.status != HttpStatusCode.SwitchingProtocols) {
            apiLog.d { "$what answered HTTP ${call.response.status.value}" }
        }
        call
    }
}

/** [path] with every segment that isn't a word (a topic, device or message id) as `{id}`: `/v1/topics/{id}/messages`. */
internal fun pathShape(path: String): String = path.split('/').joinToString("/") { if (it.isEmpty() || it.matches(routeWord)) it else "{id}" }

private val routeWord = Regex("[a-z]+|v[0-9]+")

/**
 * An HTTP client on this platform's engine (OkHttp on Android, Darwin on Apple, curl on Linux), set up by [configureWhsp] for
 * [client]: the caller says which it is (the CLI and the iPhone app share the Apple engine).
 */
expect fun whspHttpClient(client: WhspClient): HttpClient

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
        apiLog.d { "the engine cancelled its own connection: taken as a drop" }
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
            // SerializationException is one too. Its message quotes the body, which can hold a token or a vault: the class alone.
            apiLog.w { "an answer that isn't a whsp server's: HTTP ${answer.status.value}, ${e::class.simpleName}" }
            throw notWhsp(e::class.simpleName)
        }
    }

    fun notWhsp(why: String?) = Unreachable(server.http, "the answer isn't a whsp server's ($why)")

    private fun refusal(status: Int, body: String, retryAfter: String?): ServerRefusal {
        // A body that isn't a whsp error (a proxy's page) is no error code: the refusal goes by its status, and says so.
        val error = try {
            whspJson.decodeFromString<RelayError>(body)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        // The whsp server sends whole seconds; an HTTP date, which it never sends, is left out.
        val seconds = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        val message = error?.message ?: "the server answered HTTP $status"
        if (error?.error == ErrorCode.UPDATE_REQUIRED) return UpdateRequired(message, error.platform, error.minVersion, server.http)
        return ServerRefusal(status, error?.error, message, seconds, error?.limit)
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
