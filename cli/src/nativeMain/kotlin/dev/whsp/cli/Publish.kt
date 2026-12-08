package dev.whsp.cli

import dev.whsp.client.RelayClient
import dev.whsp.client.ServerUrl
import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol

/** A checked `whsp pub` command line: where to send, the payload to seal, and how long the relay keeps it. */
class PublishRequest(
    val server: ServerUrl,
    val publicKey: String,
    val topicId: String,
    val payload: NotificationPayload,
    val ttlSeconds: Int = WhspProtocol.DEFAULT_TTL_SECONDS,
)

/** `whsp pub`: seals a notification with a topic's publish key and posts the ciphertext to the relay. */
class Publish(private val relay: (ServerUrl) -> RelayClient, private val console: Console) {
    suspend fun run(request: PublishRequest): Int {
        val ciphertext = WhspCrypto.seal(request.publicKey, request.payload)
        val envelope = PublishEnvelope(ciphertext = ciphertext, ttlSeconds = request.ttlSeconds, priority = request.payload.priority)
        val stored = relay(request.server).publish(request.topicId, envelope)
        console.out("published ${stored.id}")
        // A server keeps a message no longer than its longest and shortens a longer one (docs/PROTOCOL.md §3): say so, out of the
        // way of scripts that read the line above.
        val keptSeconds = stored.expiresAtMs?.let { (it - stored.createdAtMs) / MS_PER_SECOND }
        if (keptSeconds != null && keptSeconds < request.ttlSeconds) {
            val asked = duration(request.ttlSeconds.toLong())
            console.err("whsp: this server keeps a message ${duration(keptSeconds)} at most, so it's kept that long, not $asked")
        }
        return ExitCode.OK
    }

    companion object {
        val OPTIONS = setOf("pub", "server", "title", "priority", "tag", "click", "action", "ttl")
        private const val MAX_ACTIONS = 3

        private const val KEY_HINT = "give the topic's publish key: --pub <whsp_pub_...>, or set $ENV_PUB_KEY"

        /**
         * Checks the command line. With a publish key (`--pub` or [ENV_PUB_KEY]) the one positional is the message; without one the
         * first names a topic in the signed-in account's vault and the second is the message. Either way, no message means stdin.
         */
        suspend fun parse(args: Args, env: (String) -> String?, input: Input, nowMs: Long, topics: TopicSource = NoTopics): PublishRequest {
            val key = (args.single("pub") ?: env(ENV_PUB_KEY)?.takeIf { it.isNotBlank() })?.trim()
            val ttl = args.single("ttl")?.let(::parseTtl) ?: WhspProtocol.DEFAULT_TTL_SECONDS
            if (key != null) {
                return PublishRequest(serverUrl(args, env), key, topicIdOfPublicKey(key), payload(args, args.positionals, input, nowMs), ttl)
            }

            val session = topics.session(KEY_HINT)
            checkNoServer(args, session)
            val name = args.positionals.firstOrNull() ?: throw UsageException("name the topic: whsp pub <topic> [message]; 'whsp topics' lists them")
            val payload = payload(args, args.positionals.drop(1), input, nowMs)
            val topic = topics.read(session).require(name)
            if (topic.isWebhook) {
                throw CommandFailure(
                    "'${printable(topic.name)}' is a webhook topic: post to its URL ('whsp topics url ${shellQuoted(topic.name)}') instead",
                )
            }
            return PublishRequest(session.serverUrl, topic.publicKey, topic.topicId, payload, ttl)
        }

        private val TTL_UNITS = mapOf('h' to 60 * 60, 'd' to 24 * 60 * 60)
        private const val MS_PER_SECOND = 1_000L
        private const val SECONDS_PER_MINUTE = 60L
        private const val SECONDS_PER_HOUR = 3_600L
        private const val SECONDS_PER_DAY = 86_400L

        /** `3 d`, `24 h`, or `90 min`: whole days from two, else whole hours, else minutes. */
        internal fun duration(seconds: Long): String = when {
            seconds >= 2 * SECONDS_PER_DAY && seconds % SECONDS_PER_DAY == 0L -> "${seconds / SECONDS_PER_DAY} d"
            seconds % SECONDS_PER_HOUR == 0L -> "${seconds / SECONDS_PER_HOUR} h"
            else -> "${seconds / SECONDS_PER_MINUTE} min"
        }

        /**
         * Hours or days (`1h`, `12h`, `1d`, `3d`, `7d`): from an hour up to the most any relay keeps, 30 days. A relay keeps 7 days at
         * most unless its operator changes it (whsp.dev keeps a day), and shortens a longer one (docs/PROTOCOL.md §3).
         */
        fun parseTtl(text: String): Int {
            val trimmed = text.trim().lowercase()
            val unit = TTL_UNITS[trimmed.lastOrNull()]
            val seconds = unit?.let { trimmed.dropLast(1).toIntOrNull()?.toLong()?.times(it) }
            if (seconds == null || seconds !in WhspProtocol.MIN_TTL_SECONDS..WhspProtocol.MAX_TTL_CEILING_SECONDS) {
                throw UsageException("--ttl takes hours or days from 1h, like 12h, 1d, 3d or 7d, not '$text'")
            }
            return seconds.toInt()
        }

        private fun payload(args: Args, message: List<String>, input: Input, nowMs: Long): NotificationPayload {
            val actions = args.all("action").map(::parseAction)
            if (actions.size > MAX_ACTIONS) throw UsageException("at most $MAX_ACTIONS actions")
            return NotificationPayload(
                title = args.single("title")?.takeIf { it.isNotBlank() },
                body = body(message, input),
                priority = args.single("priority")?.let(::parsePriority) ?: Priority.DEFAULT,
                tags = args.all("tag").flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() },
                clickUrl = args.single("click")?.let { checkUrl("--click", it) },
                actions = actions,
                sentAtMs = nowMs,
            )
        }

        private fun body(message: List<String>, input: Input): String {
            if (message.size > 1) throw UsageException("quote the message as one argument: whsp pub \"two words\"")
            val body = message.firstOrNull()
                ?: if (input.isTerminal) throw UsageException("give the message as an argument, or pipe it in") else input.readAll().trimEnd('\n', '\r')
            if (body.isBlank()) throw UsageException("the message is empty")
            return body
        }

        private fun parsePriority(text: String): Int = Priority.parse(text) ?: throw UsageException("--priority takes 1 to 5 or min, low, default, high, max")

        private suspend fun topicIdOfPublicKey(key: String): String {
            if (key.startsWith(WhspProtocol.SEC_PREFIX)) {
                throw UsageException("that's a secret key: publishing needs only the topic's whsp_pub_ key, and publishers shouldn't hold the other")
            }
            return try {
                WhspCrypto.deriveTopicIdFromPublic(key)
            } catch (_: IllegalArgumentException) {
                throw UsageException("--pub takes a whsp_pub_ key, as 'whsp topics key' prints it")
            }
        }

        private fun parseAction(text: String): NotificationAction {
            val label = text.substringBefore('=', "").trim()
            val url = text.substringAfter('=', "").trim()
            if (label.isEmpty() || url.isEmpty()) throw UsageException("--action takes \"Label=URL\", not '$text'")
            return NotificationAction(label, checkUrl("--action", url))
        }

        private fun checkUrl(option: String, url: String): String {
            if (!(url.startsWith("https://") || url.startsWith("http://"))) throw UsageException("$option takes an http:// or https:// URL, not '$url'")
            return url
        }
    }
}
