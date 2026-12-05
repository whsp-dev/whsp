package dev.whsp.cli

import dev.whsp.core.LiveEvent
import dev.whsp.core.RelayMessage
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.cancellation.CancellationException

/** One topic `whsp sub` reads: its vault [name] (null for a raw key), its id and its secret key. */
class SubscribeTopic(val name: String?, val topicId: String, val secretKey: String)

/**
 * A checked `whsp sub` command line. [labelled] when it follows several topics, so each message says which. [limit] is null for no
 * limit, and counts across every topic; [once] reads what's stored and doesn't wait for more. [deleteToken], the session's token,
 * deletes each message from the relay once it's shown, for a topic only this machine reads: only the account holding a topic
 * deletes its messages.
 */
class SubscribeRequest(
    val server: ServerUrl,
    val topics: List<SubscribeTopic>,
    val labelled: Boolean,
    val once: Boolean,
    val limit: Int?,
    val json: Boolean,
    val deleteToken: String? = null,
)

/**
 * `whsp sub`: replays each topic's stored messages and streams new ones, opening them locally with the topic's secret key. A dropped
 * connection is retried from the last message received, waiting longer after each failed try ([backoffMs]).
 */
class Subscribe(
    private val relay: (ServerUrl) -> RelayClient,
    private val console: Console,
    private val formatTime: (Long) -> String,
    private val sleep: suspend (Long) -> Unit,
) {
    suspend fun run(request: SubscribeRequest): Int {
        val client = relay(request.server)
        val output = Output(request, client)
        if (request.once) {
            val stored = request.topics.map { topic -> client.history(topic.topicId).map { topic to it } }.flatten()
            for ((topic, message) in stored.sortedBy { it.second.createdAtMs }) {
                if (!output.show(topic, message)) break
            }
            return ExitCode.OK
        }
        val limitReached = CompletableDeferred<Unit>()
        coroutineScope {
            val followers = request.topics.map { topic ->
                launch {
                    follow(client, request, topic, output)
                    limitReached.complete(Unit)
                }
            }
            limitReached.await()
            followers.forEach { it.cancel() }
        }
        return ExitCode.OK
    }

    /** Streams one topic until the limit is reached; a dropped connection is retried, a first one that fails throws. */
    private suspend fun follow(client: RelayClient, request: SubscribeRequest, topic: SubscribeTopic, output: Output) {
        var lastId: String? = null
        var connected = false
        var attempt = 0
        val label = if (request.labelled) "${printable(topic.name.orEmpty())}: " else ""
        while (true) {
            val problem = try {
                val done = client.stream(topic.topicId, lastId, onOpen = {
                    connected = true
                    attempt = 0
                }) { frame ->
                    output.show(topic, frame)?.let { lastId = it.id }
                    !output.full
                }
                if (done || output.full) return
                "the connection to ${request.server} closed"
            } catch (e: Unreachable) {
                if (!connected) throw e
                e.message
            }
            val wait = backoffMs(++attempt)
            console.err("whsp: $label$problem; retrying in ${wait / MS_PER_SECOND} s")
            sleep(wait)
        }
    }

    /**
     * What one run has shown: the messages seen (a reconnect may replay some) and how many, against the limit. Each topic's stream
     * delivers its frames on the HTTP engine's threads, so showing a message holds [lock]: two topics can't both take the last place
     * under the limit, or interleave their lines.
     */
    private inner class Output(private val request: SubscribeRequest, private val client: RelayClient) {
        private var deleteFailed = false

        private val lock = Mutex()
        private val seen = LinkedHashSet<String>()
        private var shown = 0

        val full: Boolean get() = request.limit != null && shown >= request.limit

        /**
         * Shows a frame's message; the message, or null when the frame isn't one. The other events (`removed`, `synced`, and any
         * `type` a newer server adds) matter to a screen that keeps messages, not to lines already printed, so they are passed over.
         */
        suspend fun show(topic: SubscribeTopic, frame: String): RelayMessage? {
            val message = try {
                cliJson.decodeFromString(LiveEvent.serializer(), frame) as? RelayMessage ?: return null
            } catch (_: SerializationException) {
                if (!isEvent(frame)) console.err("whsp: skipped a frame that isn't a relay event")
                return null
            } catch (_: IllegalArgumentException) {
                console.err("whsp: skipped a frame that isn't a relay event")
                return null
            }
            show(topic, message)
            return message
        }

        /** Whether [frame] is an event, of a `type` this CLI may not know. */
        private fun isEvent(frame: String): Boolean = try {
            cliJson.parseToJsonElement(frame).jsonObject["type"]?.jsonPrimitive?.isString == true
        } catch (_: SerializationException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }

        /** Shows [message] unless it was seen or the limit is reached; false once the limit is reached. */
        suspend fun show(topic: SubscribeTopic, message: RelayMessage): Boolean = lock.withLock { showLocked(topic, message) }

        private suspend fun showLocked(topic: SubscribeTopic, message: RelayMessage): Boolean {
            if (full) return false
            if (!seen.add(message.id)) return true
            if (seen.size > SEEN_CAP) seen.remove(seen.first())
            val payload = try {
                WhspCrypto.open(topic.secretKey, topic.topicId, message.ciphertext)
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
            val opened = OpenedMessage.of(message, payload, topic.name)
            if (request.json) console.out(opened.toJsonLine()) else opened.toPlainLines(request.labelled, formatTime).forEach(console::out)
            shown++
            request.deleteToken?.let { delete(topic, message, it) }
            return !full
        }

        /** Deletes a shown message from the relay; a failure is noted once and doesn't stop the run. */
        private suspend fun delete(topic: SubscribeTopic, message: RelayMessage, token: String) {
            val problem = try {
                client.delete(topic.topicId, message.id, token)
                null
            } catch (e: Unreachable) {
                e.message
            } catch (e: ServerRefusal) {
                "${e.message} (${e.code ?: "HTTP ${e.status}"})"
            }
            if (problem != null && !deleteFailed) console.err("whsp: couldn't delete message ${message.id} from the relay: $problem")
            deleteFailed = deleteFailed || problem != null
        }
    }

    companion object {
        val OPTIONS = setOf("sec", "server", "limit")
        val FLAGS = setOf("once", "json", "delete")
        private const val SEEN_CAP = 1000
        private const val MS_PER_SECOND = 1000
        private const val MAX_BACKOFF_MS = 30_000L
        private const val KEY_HINT = "give the topic's secret key: --sec <whsp_sec_...>, or set $ENV_SEC_KEY"

        /** 1 s, 2 s, 4 s … up to 30 s. */
        fun backoffMs(attempt: Int): Long = (1000L shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MS)

        /**
         * Checks the command line. With a secret key (`--sec` or [ENV_SEC_KEY]) it reads that topic. Without one it reads the vault
         * topic named, or every unmuted one when none is.
         */
        suspend fun parse(args: Args, env: (String) -> String?, topics: TopicSource = NoTopics): SubscribeRequest {
            val limit = args.single("limit")?.let { text ->
                text.toIntOrNull()?.takeIf { it > 0 } ?: throw UsageException("--limit takes a number above 0, not '$text'")
            }
            val key = (args.single("sec") ?: env(ENV_SEC_KEY)?.takeIf { it.isNotBlank() })?.trim()
            if (key != null) {
                val conflict = when {
                    args.positionals.isNotEmpty() -> "give a secret key or a topic name, not both"
                    args.has("delete") -> "--delete works on your topics by name: only the account holding a topic deletes its messages"
                    else -> null
                }
                if (conflict != null) throw UsageException(conflict)
                val topic = SubscribeTopic(null, topicIdOfSecretKey(key), key)
                return SubscribeRequest(serverUrl(args, env), listOf(topic), labelled = false, args.has("once"), limit, args.has("json"))
            }

            val session = topics.session(KEY_HINT)
            checkNoServer(args, session)
            if (args.positionals.size > 1) throw UsageException("sub takes one topic name, or none to follow every unmuted topic")
            val vault = topics.read(session)
            val name = args.positionals.firstOrNull()
            val chosen = if (name != null) {
                listOf(vault.require(name))
            } else {
                vault.topics.filter { !it.muted }.ifEmpty {
                    throw CommandFailure("there are no unmuted topics to follow: add one with 'whsp topics add <name>'")
                }
            }
            return SubscribeRequest(
                server = session.serverUrl,
                topics = chosen.map { SubscribeTopic(it.name, it.topicId, it.privateKey) },
                labelled = name == null,
                once = args.has("once"),
                limit = limit,
                json = args.has("json"),
                deleteToken = session.token.takeIf { args.has("delete") },
            )
        }

        private suspend fun topicIdOfSecretKey(key: String): String {
            if (key.startsWith(WhspProtocol.PUB_PREFIX)) throw UsageException("that's a publish key: reading a topic needs its whsp_sec_ key")
            return try {
                WhspCrypto.deriveTopicIdFromSecret(key)
            } catch (_: IllegalArgumentException) {
                throw UsageException("--sec takes a whsp_sec_ key, as 'whsp topics key --secret' prints it")
            }
        }
    }
}
