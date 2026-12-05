package dev.whsp.server

import dev.whsp.core.LiveEvent
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import dev.whsp.server.db.Message
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

/**
 * What the relay sends one live connection, in order: a topic's stored messages when it subscribes ([Replay]), each change after
 * ([Event]), and [TopicGone] when the topic is unregistered. A connection turns them into frames (docs/PROTOCOL.md §3).
 */
sealed interface Delivery {
    /** The stored messages of [topicId] at the moment the subscription began, oldest first; live events follow. */
    class Replay(val topicId: String, val messages: List<RelayMessage>) : Delivery

    class Event(val event: LiveEvent) : Delivery

    /** [topicId] was unregistered: it carries nothing more, and its messages are gone. */
    class TopicGone(val topicId: String) : Delivery
}

/**
 * One live connection's queue. The store adds to it under its lock, so a connection gets every change in the order the store made
 * them, its replay included. A connection too slow to keep [capacity] deliveries in hand is cut off (its queue closes): it reconnects
 * and reloads, which loses nothing, where dropping an event would leave a removed message on a screen.
 */
class Sink(capacity: Int = DEFAULT_CAPACITY) {
    private val channel = Channel<Delivery>(capacity)

    /** What the connection sends, in order; it ends when the store cut the connection off for falling behind, or on [revoked]. */
    val deliveries: ReceiveChannel<Delivery> get() = channel

    /** The session that opened the connection was revoked ([SessionSockets]): it sends nothing more and closes. */
    @Volatile
    var revoked: Boolean = false
        private set

    internal fun offer(delivery: Delivery) {
        if (!channel.trySend(delivery).isSuccess) channel.close()
    }

    internal fun revoke() {
        revoked = true
        channel.close()
    }

    companion object {
        const val DEFAULT_CAPACITY = 256
    }
}

/**
 * Blind relay store: opaque ciphertext envelopes per `topicId`, kept in SQLite until they expire (or are pushed out by
 * [maxMessagesPerTopic]), and the live connections ([Sink]s) following each topic. It is the one authority on what exists: whatever
 * it removes (an expiry, a delete, the topic's cap) goes to every connection following the topic as a `removed` event. Every change
 * and every subscription holds one lock, so a subscriber's replay and its live events never miss or double a message between them.
 *
 * It carries only topics an account registered ([register]): any other topic id is `404 unknown_topic`, and only the account that
 * holds a topic deletes its messages.
 */
class RelayStore(
    private val database: WhspDatabase,
    private val maxMessagesPerTopic: Int = 200,
    private val clock: Clock = Clock.System,
    private val maxTopicsPerAccount: Int = MAX_TOPICS_PER_ACCOUNT,
    private val maxTtlSeconds: Int = WhspProtocol.MAX_TTL_SECONDS,
) {
    private val q get() = database.q
    private val mutex = Mutex()
    private val sinks = HashMap<String, MutableSet<Sink>>()

    /** Registers [topicId] to [accountId]: true when it's new, false when this account already holds it. */
    suspend fun register(accountId: String, topicId: String): Boolean = mutex.withLock {
        if (!WhspCrypto.isValidTopicId(topicId)) badRequest("bad_topic_id", "Invalid topic_id format")
        database.db.transactionWithResult {
            val owner = q.topicOwner(topicId).executeAsOneOrNull()
            when {
                owner == accountId -> false
                owner != null -> conflict("topic_taken", "Another account holds this topic id")
                q.countTopicsForAccount(accountId).executeAsOne() >= maxTopicsPerAccount -> {
                    forbidden("topic_limit", "An account holds at most $maxTopicsPerAccount topics: remove one first")
                }
                else -> {
                    q.insertTopic(topicId, accountId, clock.nowMs())
                    true
                }
            }
        }
    }

    /** Unregisters a topic [accountId] holds and deletes its stored messages; its live connections are told it's gone. */
    suspend fun unregister(accountId: String, topicId: String) {
        mutex.withLock {
            requireOwner(accountId, topicId)
            database.db.transaction {
                q.deleteMessagesForTopic(topicId)
                q.deleteTopic(topicId, accountId)
            }
            sinks.remove(topicId)?.forEach { it.offer(Delivery.TopicGone(topicId)) }
        }
    }

    suspend fun publish(topicId: String, envelope: PublishEnvelope): RelayMessage = mutex.withLock {
        if (envelope.ttlSeconds !in WhspProtocol.MIN_TTL_SECONDS..maxTtlSeconds) {
            badRequest("bad_ttl", "ttl_seconds must be ${WhspProtocol.MIN_TTL_SECONDS} (1 h) to $maxTtlSeconds (${days(maxTtlSeconds)})")
        }
        requireTopic(topicId)
        val now = clock.nowMs()
        val message = RelayMessage(
            id = ServerCrypto.randomId(12),
            topicId = topicId,
            version = WhspProtocol.VERSION,
            ciphertext = envelope.ciphertext,
            createdAtMs = now,
            priority = envelope.priority.coerceIn(1, 5),
        )
        val pushedOut = database.db.transactionWithResult {
            q.insertMessage(
                id = message.id,
                topic_id = topicId,
                version = message.version.toLong(),
                ciphertext = message.ciphertext,
                priority = message.priority.toLong(),
                created_at_ms = now,
                expires_at_ms = now + envelope.ttlSeconds * 1000L,
            )
            q.messagesBeyondNewest(topicId, maxMessagesPerTopic.toLong()).executeAsList().onEach { q.deleteMessage(topicId, it) }
        }
        deliver(topicId, Delivery.Event(message))
        pushedOut.forEach { deliver(topicId, Delivery.Event(RemovedEvent(it, topicId))) }
        message
    }

    /**
     * Has [sink] follow [topicId]: it gets the stored messages after [sinceId] as one [Delivery.Replay], then every change, until
     * [unsubscribe]. Subscribing a topic the sink already follows replays it again. With [accountId], only a topic that account holds.
     */
    suspend fun subscribe(topicId: String, sink: Sink, sinceId: String? = null, accountId: String? = null) {
        mutex.withLock {
            if (accountId == null) requireTopic(topicId) else requireOwner(accountId, topicId)
            sink.offer(Delivery.Replay(topicId, readSince(topicId, sinceId)))
            sinks.getOrPut(topicId) { LinkedHashSet() }.add(sink)
        }
    }

    /** Stops [sink] following every topic, when its connection ends. */
    suspend fun unsubscribe(sink: Sink) {
        mutex.withLock {
            sinks.values.forEach { it.remove(sink) }
            sinks.entries.removeAll { it.value.isEmpty() }
        }
    }

    suspend fun history(topicId: String, sinceId: String? = null): List<RelayMessage> = mutex.withLock {
        requireTopic(topicId)
        readSince(topicId, sinceId)
    }

    /** Deletes one stored message from a topic [accountId] holds; true when it existed. Its live connections are told. */
    suspend fun delete(accountId: String, topicId: String, messageId: String): Boolean = mutex.withLock {
        requireOwner(accountId, topicId)
        val deleted = q.deleteMessage(topicId, messageId).value > 0
        if (deleted) deliver(topicId, Delivery.Event(RemovedEvent(messageId, topicId)))
        deleted
    }

    /** Whether an account holds [topicId]. */
    suspend fun isRegistered(topicId: String): Boolean = mutex.withLock { q.topicOwner(topicId).executeAsOneOrNull() != null }

    /** Deletes the messages whose time is up and tells the connections following their topics. */
    suspend fun reap() {
        mutex.withLock {
            val now = clock.nowMs()
            val expired = database.db.transactionWithResult {
                q.expiredMessages(now).executeAsList().also { q.deleteExpiredMessages(now) }
            }
            expired.forEach { deliver(it.topic_id, Delivery.Event(RemovedEvent(it.id, it.topic_id))) }
        }
    }

    private fun deliver(topicId: String, delivery: Delivery) {
        sinks[topicId]?.forEach { it.offer(delivery) }
    }

    private fun requireTopic(topicId: String) {
        if (q.topicOwner(topicId).executeAsOneOrNull() == null) unknownTopic()
    }

    /** Another account's topic is refused as unknown too: whose a topic is stays between that account and the server. */
    private fun requireOwner(accountId: String, topicId: String) {
        if (q.topicOwner(topicId).executeAsOneOrNull() != accountId) unknownTopic()
    }

    private fun unknownTopic(): Nothing = notFound("unknown_topic", "No account holds this topic: topics are made while signed in")

    /** An unknown [sinceId] (expired, trimmed, deleted or made up) replays everything still stored. */
    private fun readSince(topicId: String, sinceId: String?): List<RelayMessage> {
        val afterSeq = sinceId?.takeIf { it.isNotBlank() }?.let { q.seqOfMessage(topicId, it).executeAsOneOrNull() } ?: 0L
        return q.messagesAfter(topicId, afterSeq, clock.nowMs()).executeAsList().map { it.toRelayMessage() }
    }

    private fun Message.toRelayMessage() = RelayMessage(
        id = id,
        topicId = topic_id,
        version = version.toInt(),
        ciphertext = ciphertext,
        createdAtMs = created_at_ms,
        priority = priority.toInt(),
    )

    companion object {
        const val MAX_TOPICS_PER_ACCOUNT = WhspProtocol.MAX_TOPICS_PER_ACCOUNT

        private const val SECONDS_PER_HOUR = 3_600
        private const val SECONDS_PER_DAY = 86_400

        /** `7 d`, or hours when not whole days. */
        fun days(seconds: Int): String = if (seconds % SECONDS_PER_DAY == 0) "${seconds / SECONDS_PER_DAY} d" else "${seconds / SECONDS_PER_HOUR} h"
    }
}
