package dev.whsp.cli

import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlin.coroutines.cancellation.CancellationException

internal val cliJson = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = true
}

/**
 * The server answered with a refusal: [code] is its stable error code (null when the body wasn't a whsp error), [message] its
 * sentence, and [retryAfterSeconds] its `Retry-After` in seconds, when it sent one (on `429 rate_limited`).
 */
class ServerRefusal(val status: Int, val code: String?, message: String, val retryAfterSeconds: Long? = null) : Exception(message)

/** Why a request failed, in a sentence: each HTTP engine words its errors its own way. */
internal expect fun networkReason(e: Throwable): String?

/** The server couldn't be reached, or the connection failed before it answered. */
class Unreachable(server: String, reason: String) : Exception("can't reach $server: $reason")

/** A relay's base URL: `http` or `https`, without a trailing slash. */
class ServerUrl private constructor(val http: String) {
    val ws: String get() = "ws" + http.removePrefix("http")

    override fun toString() = http

    companion object {
        fun parse(raw: String): ServerUrl {
            val url = raw.trim().trimEnd('/')
            val host = url.substringAfter("://", "")
            if (!(url.startsWith("http://") || url.startsWith("https://")) || host.isEmpty()) {
                throw UsageException("the server must be an http:// or https:// URL, not '$raw'")
            }
            return ServerUrl(url)
        }
    }
}

/** Often enough that a dead connection is noticed, and kept open through proxies that drop idle ones. */
private const val PING_INTERVAL_MS = 30_000L

/** What the CLI's HTTP client needs: WebSockets with keep-alive pings, and timeouts it sets per request. */
fun HttpClientConfig<*>.configureWhsp() {
    install(HttpTimeout)
    install(WebSockets) { pingIntervalMillis = PING_INTERVAL_MS }
    expectSuccess = false
}

/** The relay routes the CLI uses (docs/PROTOCOL.md §3). Refusals become [ServerRefusal], network failures [Unreachable]. */
class RelayClient(private val http: HttpClient, private val server: ServerUrl) {
    private val api = Api(http, server)

    suspend fun publish(topicId: String, envelope: PublishEnvelope): RelayMessage = api.decode(
        api.send {
            post("${server.http}/v1/topics/$topicId") {
                timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
                setBody(TextContent(cliJson.encodeToString(envelope), ContentType.Application.Json))
            }
        },
    )

    /** Stored messages after [since], oldest first. */
    suspend fun history(topicId: String, since: String? = null): List<RelayMessage> = api.decode(
        api.send {
            get("${server.http}/v1/topics/$topicId/messages") {
                timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
                since?.let { parameter("since", it) }
            }
        },
    )

    /** Deletes a stored message with the [token] of the account holding the topic; false when the relay no longer has it. */
    suspend fun delete(topicId: String, messageId: String, token: String): Boolean {
        val answer = api.send {
            delete("${server.http}/v1/topics/$topicId/messages/$messageId") {
                timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
        if (answer.status == HttpStatusCode.NotFound) return false
        api.check(answer)
        return true
    }

    /**
     * Streams the topic: stored messages after [since], then live ones, each frame's text passed to [onFrame] until it returns false.
     * [onOpen] runs once the server accepts the connection. True when [onFrame] ended it, false when the server closed it. A topic
     * the relay refuses (closed with `1008` and an error code) throws that refusal: retrying it would never help.
     */
    suspend fun stream(topicId: String, since: String?, onOpen: () -> Unit, onFrame: suspend (String) -> Boolean): Boolean {
        var stopped = false
        var refused: CloseReason? = null
        api.call {
            http.webSocket("${server.ws}/v1/topics/$topicId/ws", request = { since?.let { parameter("since", it) } }) {
                onOpen()
                for (frame in incoming) {
                    if (frame is Frame.Text && !onFrame(frame.readText())) {
                        stopped = true
                        close(CloseReason(CloseReason.Codes.NORMAL, "done"))
                        break
                    }
                }
                if (!stopped) refused = closeReason.await()?.takeIf { it.knownReason == CloseReason.Codes.VIOLATED_POLICY }
            }
        }
        refused?.let { throw topicRefusal(it.message) }
        return stopped
    }

    private fun topicRefusal(code: String) = when (code) {
        "unknown_topic" -> ServerRefusal(HttpStatusCode.NotFound.value, code, "No account holds this topic: topics are made while signed in")
        else -> ServerRefusal(HttpStatusCode.BadRequest.value, code, "the relay refused this topic")
    }
}

internal const val REQUEST_TIMEOUT_MS = 30_000L

/** A server's answer to one request, read whole. */
internal class Answer(val status: HttpStatusCode, val body: String, val retryAfter: String? = null)

/** Requests to one whsp server: a failed connection becomes [Unreachable], a refusal [ServerRefusal], an answer decodes as JSON. */
internal class Api(private val http: HttpClient, private val server: ServerUrl) {
    suspend fun send(request: suspend HttpClient.() -> HttpResponse): Answer = call {
        val response = http.request()
        Answer(response.status, response.bodyAsText(), response.headers[HttpHeaders.RetryAfter])
    }

    suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Each engine (Darwin, curl, the test engine) throws its own types for a refused connection, a timeout or a broken TLS
        // handshake; to the person running the CLI they are all one thing.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        throw Unreachable(server.http, networkReason(e)?.lines()?.first() ?: e::class.simpleName ?: "unknown error")
    }

    /** Throws the refusal when [answer] is one. */
    fun check(answer: Answer) {
        if (!answer.status.isSuccess()) throw refusal(answer.status.value, answer.body, answer.retryAfter)
    }

    inline fun <reified T> decode(answer: Answer): T = decode(answer, serializer<T>())

    fun <T> decode(answer: Answer, deserializer: DeserializationStrategy<T>): T {
        check(answer)
        return try {
            cliJson.decodeFromString(deserializer, answer.body)
        } catch (e: SerializationException) {
            throw Unreachable(server.http, "the answer isn't a whsp server's (${e::class.simpleName})")
        } catch (e: IllegalArgumentException) {
            throw Unreachable(server.http, "the answer isn't a whsp server's (${e::class.simpleName})")
        }
    }

    private fun refusal(status: Int, body: String, retryAfter: String?): ServerRefusal {
        val error = try {
            cliJson.decodeFromString<RelayError>(body)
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
