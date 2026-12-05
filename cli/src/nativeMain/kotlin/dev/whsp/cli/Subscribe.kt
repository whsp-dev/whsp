package dev.whsp.cli

import dev.whsp.core.RelayMessage
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import kotlinx.serialization.SerializationException
import kotlin.coroutines.cancellation.CancellationException

/** A checked `whsp sub` command line. [limit] is null for no limit; [once] reads what's stored and doesn't wait for more. */
class SubscribeRequest(val server: ServerUrl, val secretKey: String, val topicId: String, val once: Boolean, val limit: Int?, val json: Boolean)

/**
 * `whsp sub`: replays a topic's stored messages and streams new ones, opening each locally with the secret key. A dropped connection
 * is retried from the last message received, waiting longer after each failed try ([backoffMs]).
 */
class Subscribe(
    private val relay: (ServerUrl) -> RelayClient,
    private val console: Console,
    private val formatTime: (Long) -> String,
    private val sleep: suspend (Long) -> Unit,
) {
    suspend fun run(request: SubscribeRequest): Int {
        val session = Session(request)
        val client = relay(request.server)
        if (request.once) {
            for (message in client.history(request.topicId)) {
                if (!session.show(message)) break
            }
            return ExitCode.OK
        }
        var connected = false
        var attempt = 0
        while (true) {
            val problem = try {
                val done = client.stream(request.topicId, session.lastId, onOpen = {
                    connected = true
                    attempt = 0
                }) { frame -> session.show(frame) }
                if (done) return ExitCode.OK
                "the connection to ${request.server} closed"
            } catch (e: Unreachable) {
                if (!connected) throw e
                e.message
            }
            val wait = backoffMs(++attempt)
            console.err("whsp: $problem; retrying in ${wait / MS_PER_SECOND} s")
            sleep(wait)
        }
    }

    /** One run's state: the messages seen (a reconnect may replay some), the last id for the next `since`, and the count so far. */
    private inner class Session(private val request: SubscribeRequest) {
        var lastId: String? = null
        private val seen = LinkedHashSet<String>()
        private var shown = 0

        /** Shows a frame's message; false once the limit is reached. */
        suspend fun show(frame: String): Boolean {
            val message = try {
                cliJson.decodeFromString<RelayMessage>(frame)
            } catch (_: SerializationException) {
                console.err("whsp: skipped a frame that isn't a relay message")
                return true
            }
            return show(message)
        }

        suspend fun show(message: RelayMessage): Boolean {
            lastId = message.id
            if (!seen.add(message.id)) return true
            if (seen.size > SEEN_CAP) seen.remove(seen.first())
            val payload = try {
                WhspCrypto.open(request.secretKey, request.topicId, message.ciphertext)
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Anyone who knows the topic id can post to it; a message this key can't open (a wrong key, garbage, a newer format)
                // is skipped, whatever the crypto provider or the JSON decoder threw.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                console.err("whsp: skipped message ${message.id}: it doesn't open with this key (${e::class.simpleName})")
                return true
            }
            val opened = OpenedMessage.of(message, payload)
            if (request.json) console.out(opened.toJsonLine()) else opened.toPlainLines(formatTime).forEach(console::out)
            shown++
            return request.limit == null || shown < request.limit
        }
    }

    companion object {
        val OPTIONS = setOf("sec", "server", "limit")
        val FLAGS = setOf("once", "json")
        private const val SEEN_CAP = 1000
        private const val MS_PER_SECOND = 1000
        private const val MAX_BACKOFF_MS = 30_000L

        /** 1 s, 2 s, 4 s … up to 30 s. */
        fun backoffMs(attempt: Int): Long = (1000L shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MS)

        suspend fun parse(args: Args, env: (String) -> String?): SubscribeRequest {
            if (args.positionals.isNotEmpty()) {
                throw UsageException("subscribing by topic name needs whsp login, which isn't here yet: use --sec <whsp_sec_...>")
            }
            val key = (args.single("sec") ?: env(ENV_SEC_KEY)?.takeIf { it.isNotBlank() })?.trim()
                ?: throw UsageException("give the topic's secret key: --sec <whsp_sec_...>, or set $ENV_SEC_KEY")
            val limit = args.single("limit")?.let { text ->
                text.toIntOrNull()?.takeIf { it > 0 } ?: throw UsageException("--limit takes a number above 0, not '$text'")
            }
            return SubscribeRequest(serverUrl(args, env), key, topicIdOfSecretKey(key), args.has("once"), limit, args.has("json"))
        }

        private suspend fun topicIdOfSecretKey(key: String): String {
            if (key.startsWith(WhspProtocol.PUB_PREFIX)) throw UsageException("that's a publish key: reading a topic needs its whsp_sec_ key")
            return try {
                WhspCrypto.deriveTopicIdFromSecret(key)
            } catch (_: IllegalArgumentException) {
                throw UsageException("--sec takes a whsp_sec_ key, as whsp keygen prints it")
            }
        }
    }
}
