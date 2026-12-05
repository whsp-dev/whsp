package dev.whsp.server

import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import dev.whsp.server.db.Message
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Blind relay store: opaque ciphertext envelopes per `topicId`, kept in SQLite until they expire (or are pushed out by
 * [maxMessagesPerTopic]), with an in-memory live feed per subscribed topic. Publishing and subscribing share one lock so a
 * subscriber's replay and live stream never miss or double a message between them.
 *
 * It carries only topics an account registered ([register]): any other topic id is `404 unknown_topic`, and only the account that
 * holds a topic deletes its messages.
 */
class RelayStore(
    private val database: WhspDatabase,
    private val maxMessagesPerTopic: Int = 200,
    private val clock: Clock = Clock.System,
    private val maxTopicsPerAccount: Int = MAX_TOPICS_PER_ACCOUNT,
) {
    private val q get() = database.q
    private val mutex = Mutex()
    private val feeds = HashMap<String, MutableSharedFlow<RelayMessage>>()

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

    /** Unregisters a topic [accountId] holds, and deletes its stored messages. */
    suspend fun unregister(accountId: String, topicId: String) {
        mutex.withLock {
            requireOwner(accountId, topicId)
            database.db.transaction {
                q.deleteMessagesForTopic(topicId)
                q.deleteTopic(topicId, accountId)
            }
            feeds.remove(topicId)
        }
    }

    suspend fun publish(topicId: String, envelope: PublishEnvelope): RelayMessage = mutex.withLock {
        requireTopic(topicId)
        val now = clock.nowMs()
        val ttl = envelope.ttlSeconds.coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS)
        val message = RelayMessage(
            id = ServerCrypto.randomId(12),
            topicId = topicId,
            version = WhspProtocol.VERSION,
            ciphertext = envelope.ciphertext,
            createdAtMs = now,
            priority = envelope.priority.coerceIn(1, 5),
        )
        database.db.transaction {
            q.insertMessage(
                id = message.id,
                topic_id = topicId,
                version = message.version.toLong(),
                ciphertext = message.ciphertext,
                priority = message.priority.toLong(),
                created_at_ms = now,
                expires_at_ms = now + ttl * 1000L,
            )
            q.trimTopic(topicId, maxMessagesPerTopic.toLong())
        }
        feeds[topicId]?.tryEmit(message)
        message
    }

    /** Stored messages after [sinceId] and the topic's live feed, taken under the publish lock so nothing falls between. */
    suspend fun subscribe(topicId: String, sinceId: String? = null): Pair<List<RelayMessage>, Flow<RelayMessage>> = mutex.withLock {
        requireTopic(topicId)
        val feed = feeds.getOrPut(topicId) { MutableSharedFlow(extraBufferCapacity = 64) }
        readSince(topicId, sinceId) to feed.asSharedFlow()
    }

    suspend fun history(topicId: String, sinceId: String? = null): List<RelayMessage> = mutex.withLock {
        requireTopic(topicId)
        readSince(topicId, sinceId)
    }

    /** Deletes one stored message from a topic [accountId] holds; true when it existed. */
    suspend fun delete(accountId: String, topicId: String, messageId: String): Boolean = mutex.withLock {
        requireOwner(accountId, topicId)
        q.deleteMessage(topicId, messageId).value > 0
    }

    /** Whether an account holds [topicId]. */
    suspend fun isRegistered(topicId: String): Boolean = mutex.withLock { q.topicOwner(topicId).executeAsOneOrNull() != null }

    /** Drops expired messages and the live feeds nobody listens to any more. */
    suspend fun reap() {
        mutex.withLock {
            q.deleteExpiredMessages(clock.nowMs())
            feeds.entries.removeAll { it.value.subscriptionCount.value == 0 }
        }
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
        const val MIN_TTL_SECONDS = 60
        const val MAX_TTL_SECONDS = 7 * 86_400
        const val MAX_TOPICS_PER_ACCOUNT = WhspProtocol.MAX_TOPICS_PER_ACCOUNT
    }
}
