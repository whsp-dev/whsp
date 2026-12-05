package dev.whsp.server

import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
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
 */
class RelayStore(
    private val database: WhspDatabase,
    private val maxMessagesPerTopic: Int = 200,
    private val clock: Clock = Clock.System,
) {
    private val q get() = database.q
    private val mutex = Mutex()
    private val feeds = HashMap<String, MutableSharedFlow<RelayMessage>>()

    suspend fun publish(topicId: String, envelope: PublishEnvelope): RelayMessage = mutex.withLock {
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
    suspend fun subscribe(topicId: String, sinceId: String? = null): Pair<List<RelayMessage>, Flow<RelayMessage>> =
        mutex.withLock {
            val feed = feeds.getOrPut(topicId) { MutableSharedFlow(extraBufferCapacity = 64) }
            readSince(topicId, sinceId) to feed.asSharedFlow()
        }

    suspend fun history(topicId: String, sinceId: String? = null): List<RelayMessage> =
        mutex.withLock { readSince(topicId, sinceId) }

    /** Deletes one stored message; true when it existed. */
    suspend fun delete(topicId: String, messageId: String): Boolean =
        mutex.withLock { q.deleteMessage(topicId, messageId).value > 0 }

    /** Drops expired messages and the live feeds nobody listens to any more. */
    suspend fun reap() {
        mutex.withLock {
            q.deleteExpiredMessages(clock.nowMs())
            feeds.entries.removeAll { it.value.subscriptionCount.value == 0 }
        }
    }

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
    }
}
