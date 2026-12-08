package dev.whsp.cli

import dev.whsp.client.RelayClient
import dev.whsp.client.ServerRefusal
import dev.whsp.client.ServerUrl
import dev.whsp.client.Unreachable
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.Versions
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.util.logging.LogLevel
import io.ktor.util.logging.Logger
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.io.readByteArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A checked `whsp bridge` command line: where to listen, and the relay to send to. */
class BridgeRequest(val host: String, val port: Int, val server: ServerUrl)

/**
 * `whsp bridge`: listens for notifications in ntfy's publishing format ([BridgeInput], docs/BRIDGE.md), seals each one on this
 * machine with the publish key in its request, and posts only the ciphertext to the relay. It holds no secret key and no session
 * and keeps nothing between requests, so whoever reaches it can send to a topic whose publish key they have, and read nothing.
 * [minimum] is the relay's minimum for the bridge (`/v1/config`), checked at start and hourly by [sleep].
 */
class Bridge(
    private val relay: RelayClient,
    private val console: Console,
    private val nowMs: () -> Long,
    private val minimum: suspend () -> String? = { null },
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private var server: EmbeddedServer<*, *>? = null

    /** Completes when the server has stopped: by [stop], or by Ktor's own SIGINT and SIGTERM handler (Ctrl-C, `docker stop`). */
    private val stopped = CompletableDeferred<Unit>()

    /** Starts listening on [host] and [port] and answers the port, the one the system picked when [port] is `0`. */
    suspend fun start(host: String, port: Int): Int {
        val engine = embeddedServer(
            CIO,
            applicationEnvironment { log = KtorLog(console) },
            configure = {
                connector {
                    this.host = host
                    this.port = port
                }
            },
        ) {
            install(createApplicationPlugin("WhspBridge") { onCall { call -> answer(call) } })
        }
        engine.monitor.subscribe(ApplicationStopped) { stopped.complete(Unit) }
        engine.startSuspend(wait = false)
        server = engine
        return engine.engine.resolvedConnectors().first().port
    }

    suspend fun stop() {
        server?.stopSuspend(gracePeriodMillis = 0, timeoutMillis = STOP_TIMEOUT_MS)
        server = null
    }

    /** Runs the command: starts, says where, and serves until stopped, then exits. */
    suspend fun serve(request: BridgeRequest): Int {
        val port = try {
            start(request.host, request.port)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Each engine and platform throws its own exception when it can't bind (the port taken, an address it doesn't have).
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw CommandFailure("can't listen on ${request.host}:${request.port}: ${e.message ?: e::class.simpleName}")
        }
        val origin = "http://${if (':' in request.host) "[${request.host}]" else request.host}:$port"
        console.out("whsp bridge: listening on $origin, sealing for ${request.server}")
        console.out("Send to $origin/<publish key>, as 'whsp topics key <topic>' prints it. Ctrl-C stops it.")
        if (request.host !in LOOPBACK) {
            console.err(
                "whsp bridge: reachable beyond this machine. What's sent to it is plain text until it's sealed here: " +
                    "keep it on a network you trust, never open to the internet.",
            )
        }
        // Ktor catches SIGINT and SIGTERM to stop the server; waiting on anything else would leave the process running after it.
        coroutineScope {
            val watch = launch {
                while (true) {
                    checkVersion(request.server)
                    sleep(VERSION_CHECK_MS)
                }
            }
            stopped.await()
            watch.cancel()
        }
        return ExitCode.OK
    }

    /**
     * Says so when the relay's minimum for the bridge is past this one, and whether it is. It keeps running either way, so a
     * container isn't restarted in a loop: the relay refuses each message (`426 update_required`), passed on to the app that sent it.
     * A relay it can't ask now is asked again at the next check.
     */
    suspend fun checkVersion(server: ServerUrl): Boolean {
        val needed = try {
            minimum()
        } catch (_: Unreachable) {
            null
        } catch (_: ServerRefusal) {
            null
        }
        if (!Versions.isBelow(VERSION, needed)) return false
        console.err(
            "whsp bridge: update required: this bridge ($VERSION) is too old for $server, which needs $needed or later: " +
                "pull the new image and recreate the container",
        )
        return true
    }

    private suspend fun answer(call: ApplicationCall) {
        val reply = try {
            if (call.request.httpMethod == HttpMethod.Get && call.request.path() == "/health") {
                Reply(
                    HttpStatusCode.OK.value,
                    buildJsonObject {
                        put("status", "ok")
                        put("service", "whsp-bridge")
                    },
                )
            } else {
                val request = BridgeCall(call.request.httpMethod.value, call.request.uri, { call.request.headers[it] }, readBody(call))
                send(BridgeInput.parse(request, nowMs()))
            }
        } catch (e: BridgeRefusal) {
            refusal(e.status, e.code, e.message.orEmpty()).copy(allow = e.allow)
        } catch (e: ServerRefusal) {
            refusal(e.status, e.code ?: "relay_refused", "the whsp server refused it: ${e.message}", e.limit).copy(retryAfter = e.retryAfterSeconds)
        } catch (e: Unreachable) {
            refusal(HttpStatusCode.BadGateway.value, "relay_unreachable", e.message.orEmpty())
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Whatever else fails is answered 500 rather than dropping the connection; the log names only its class.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            console.err("whsp bridge: failed: ${e::class.simpleName}")
            refusal(HttpStatusCode.InternalServerError.value, "server_error", "the bridge failed")
        }
        reply.allow?.let { call.response.header(HttpHeaders.Allow, it) }
        reply.retryAfter?.let { call.response.header(HttpHeaders.RetryAfter, it.toString()) }
        call.respondText(reply.body.toString(), ContentType.Application.Json, HttpStatusCode.fromValue(reply.status))
    }

    private suspend fun send(message: BridgeMessage): Reply {
        val ciphertext = try {
            WhspCrypto.seal(message.publicKey, message.payload)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // The key decoded to 65 bytes (BridgeInput checked) but isn't a P-256 point: the provider says so its own way.
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            throw BridgeRefusal(HttpStatusCode.BadRequest.value, "bad_key", "that publish key isn't a key: copy it whole")
        }
        if (ciphertext.length > WhspProtocol.MAX_CIPHERTEXT_CHARS) throw tooLarge()
        val envelope = PublishEnvelope(ciphertext = ciphertext, ttlSeconds = message.ttlSeconds, priority = message.payload.priority)
        val stored = relay.publish(message.topicId, envelope)
        console.out("sent ${stored.id}")
        return Reply(
            HttpStatusCode.OK.value,
            buildJsonObject {
                put("id", stored.id)
                put("time", stored.createdAtMs / MS_PER_SECOND)
                stored.expiresAtMs?.let { put("expires", it / MS_PER_SECOND) }
                put("event", "message")
            },
        )
    }

    /** The body as text, refused past [MAX_BODY_BYTES] before more of it is read. */
    private suspend fun readBody(call: ApplicationCall): String {
        val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (length != null && length > MAX_BODY_BYTES) throw tooLarge()
        val bytes = call.receiveChannel().readBuffer(MAX_BODY_BYTES + 1L).readByteArray()
        if (bytes.size > MAX_BODY_BYTES) throw tooLarge()
        return bytes.decodeToString()
    }

    private fun tooLarge() = BridgeRefusal(
        HttpStatusCode.PayloadTooLarge.value,
        "payload_too_large",
        "the message is too large: whsp carries about 48 KB sealed",
    )

    private fun refusal(status: Int, code: String, message: String, limit: Int? = null): Reply {
        console.err("whsp bridge: refused $status $code")
        return Reply(
            status,
            buildJsonObject {
                put("error", code)
                put("message", message)
                limit?.let { put("limit", it) }
            },
        )
    }

    /**
     * Ktor's own log, kept out of the command's output: its start-up lines say what the command already does, and its messages can
     * quote a request's path, which holds a publish key. A failure it logs is named by class only; what the bridge must say about
     * a request, [answer] says, and a failure to listen reaches [serve] as an exception.
     */
    private class KtorLog(private val console: Console) : Logger {
        override val level: LogLevel get() = LogLevel.ERROR

        override fun error(message: String) = Unit

        override fun error(message: String, cause: Throwable) = console.err("whsp bridge: failed: ${cause::class.simpleName}")

        override fun warn(message: String) = Unit

        override fun warn(message: String, cause: Throwable) = Unit

        override fun info(message: String) = Unit

        override fun info(message: String, cause: Throwable) = Unit

        override fun debug(message: String) = Unit

        override fun debug(message: String, cause: Throwable) = Unit

        override fun trace(message: String) = Unit

        override fun trace(message: String, cause: Throwable) = Unit
    }

    private data class Reply(val status: Int, val body: JsonObject, val allow: String? = null, val retryAfter: Long? = null)

    companion object {
        val OPTIONS = setOf("listen", "server")
        const val DEFAULT_LISTEN = "127.0.0.1:8090"

        /** How often an outdated bridge says so: once an hour, never per message. */
        const val VERSION_CHECK_MS = 60 * 60 * 1000L

        /** About what fits the relay's `64 KB` of ciphertext once sealed and encoded; the sealed size is checked again. */
        const val MAX_BODY_BYTES = 48 * 1024

        private val LOOPBACK = setOf("127.0.0.1", "localhost", "::1")
        private const val MAX_PORT = 65_535
        private const val MS_PER_SECOND = 1000L
        private const val STOP_TIMEOUT_MS = 1000L

        fun parse(args: Args, env: (String) -> String?): BridgeRequest {
            if (args.positionals.isNotEmpty()) throw UsageException("bridge takes no arguments: each request names its topic's publish key")
            val listen = args.single("listen") ?: DEFAULT_LISTEN
            val host = listen.trim().substringBeforeLast(':', "").removePrefix("[").removeSuffix("]")
            val port = listen.trim().substringAfterLast(':').toIntOrNull()
            if (host.isEmpty() || port == null || port !in 0..MAX_PORT) {
                throw UsageException("--listen takes host:port, like 127.0.0.1:8090 or 0.0.0.0:8090, not '$listen'")
            }
            return BridgeRequest(host, port, serverUrl(args, env))
        }
    }
}
