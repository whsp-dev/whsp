package dev.whsp.server

import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.WhspProtocol
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/**
 * Bounded in-memory blind relay store holding only opaque ciphertext envelopes per `topicId`.
 * Swap or back with SQLDelight in v0.2 for durable offline queuing across server restarts.
 */
class RelayStore(
    private val maxMessagesPerTopic: Int = 200,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private class TopicChannel(
        val buffer: ArrayDeque<RelayMessage> = ArrayDeque(),
        val feed: MutableSharedFlow<RelayMessage> = MutableSharedFlow(extraBufferCapacity = 64),
    )

    private val mutex = Mutex()
    private val channels = LinkedHashMap<String, TopicChannel>()
    private var seq: Long = 0

    suspend fun publish(topicId: String, envelope: PublishEnvelope): RelayMessage {
        val msg = mutex.withLock {
            val channel = channels.getOrPut(topicId) { TopicChannel() }
            seq += 1
            val createdMs = nowMs()
            val message = RelayMessage(
                id = "${createdMs}_$seq",
                topicId = topicId,
                version = envelope.version.coerceAtLeast(WhspProtocol.VERSION),
                ciphertext = envelope.ciphertext,
                createdAtMs = createdMs,
                priority = envelope.priority.coerceIn(1, 5),
            )
            if (channel.buffer.size >= maxMessagesPerTopic) {
                channel.buffer.removeFirst()
            }
            channel.buffer.addLast(message)
            channel.feed.tryEmit(message)
            message
        }
        return msg
    }

    /** Returns buffered opaque messages and a live stream registered under the same lock to prevent gaps. */
    suspend fun subscribe(topicId: String, sinceId: String? = null): Pair<List<RelayMessage>, Flow<RelayMessage>> =
        mutex.withLock {
            val channel = channels.getOrPut(topicId) { TopicChannel() }
            val replay = sliceSince(channel.buffer, sinceId)
            replay to channel.feed.asSharedFlow()
        }

    suspend fun history(topicId: String, sinceId: String? = null): List<RelayMessage> =
        mutex.withLock {
            val channel = channels[topicId] ?: return@withLock emptyList()
            sliceSince(channel.buffer, sinceId)
        }

    private fun sliceSince(buffer: ArrayDeque<RelayMessage>, sinceId: String?): List<RelayMessage> {
        if (sinceId.isNullOrBlank()) return buffer.toList()
        val list = buffer.toList()
        val idx = list.indexOfFirst { it.id == sinceId }
        return if (idx >= 0) list.drop(idx + 1) else list
    }
}
