package dev.whsp.data

import dev.whsp.client.AccountEvent
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.core.LiveEvent
import dev.whsp.core.MessagePage
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncPage
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * An account's history as the server keeps it, numbered change by change ([store], [remove]), answering sync and history as
 * docs/PROTOCOL.md §3 says. The socket replays from the cursor, says `synced`, then streams what [live] is given, until the test
 * [drop]s it.
 */
class FakeFeed : AccountFeed {
    private val log = mutableListOf<LiveEvent>()
    private val held = mutableMapOf<String, RelayMessage>()
    private var seq = 0L
    private var socket: Channel<LiveEvent?>? = null

    var unreachable = false
    var cursorExpired = false
    var tokenRevoked = false

    /** Every request and the socket are refused as too old for the server, while set. */
    var updateRequired = false

    /** A topic whose pages the server refuses as `unknown_topic`, as it does one the account no longer holds. */
    var unknownTopic: String? = null
    val histories = mutableListOf<Pair<Long?, CacheFilter>>()
    var connections = 0

    fun store(topic: String = "ta", priority: Int = 3, expiresAtMs: Long? = null): RelayMessage {
        val message = RelayMessage("m${++seq}", topic, 1, "sealed-$seq", 1_800_000_000_000 + seq, priority, seq, expiresAtMs)
        held[message.id] = message
        log += message
        socket?.trySend(message)
        return message
    }

    fun remove(id: String) {
        val message = held.remove(id) ?: return
        val event = RemovedEvent(id, message.topicId, ++seq)
        log += event
        socket?.trySend(event)
    }

    fun removeTopic(topic: String) {
        held.values.removeAll { it.topicId == topic }
        val event = TopicRemovedEvent(topic, ++seq)
        log += event
        socket?.trySend(event)
    }

    val deleted = mutableListOf<String>()

    override suspend fun delete(token: String, topicId: String, messageId: String): Boolean {
        check()
        deleted += messageId
        val held = messageId in this.held
        remove(messageId)
        return held
    }

    /** Ends the open socket as a dropped connection does. */
    fun drop() {
        socket?.trySend(null)
    }

    override fun sync(token: String, since: Long): Flow<SyncPage> = flow {
        check()
        emit(SyncPage(log.filter { seqOf(it) > since }, seq, more = false))
    }

    override suspend fun history(token: String, before: Long?, limit: Int, filter: CacheFilter): MessagePage {
        check()
        if (filter.topic != null && filter.topic == unknownTopic) throw ServerRefusal(404, ErrorCode.UNKNOWN_TOPIC, "no such topic")
        histories += before to filter
        val older = held.values.filter { (before == null || it.seq!! < before) && filter.matches(it) }.sortedByDescending { it.seq }
        return MessagePage(older.take(limit), seq, more = older.size > limit)
    }

    override fun follow(token: String, since: Long): Flow<AccountEvent> = flow {
        check()
        connections++
        val channel = Channel<LiveEvent?>(Channel.UNLIMITED)
        socket = channel
        log.filter { seqOf(it) > since }.forEach { emit(AccountEvent(it, seqOf(it))) }
        emit(AccountEvent(SyncedEvent(seq = seq), seq))
        for (event in channel) {
            if (event == null) throw Unreachable("http://whsp.test", "dropped")
            emit(AccountEvent(event, seqOf(event)))
        }
    }

    private fun check() {
        if (unreachable) throw Unreachable("http://whsp.test", "connection refused")
        if (tokenRevoked) throw ServerRefusal(401, ErrorCode.INVALID_TOKEN, "revoked")
        if (updateRequired) throw ServerRefusal(426, ErrorCode.UPDATE_REQUIRED, "the server closed the connection (update_required)")
        if (cursorExpired) {
            cursorExpired = false
            log.clear()
            throw ServerRefusal(410, ErrorCode.CURSOR_EXPIRED, "gone")
        }
    }

    private fun seqOf(event: LiveEvent): Long = when (event) {
        is RelayMessage -> event.seq!!
        is RemovedEvent -> event.seq!!
        is TopicRemovedEvent -> event.seq
        else -> 0
    }
}
