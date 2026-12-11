package dev.whsp.ui.inbox

import dev.whsp.client.ServerRefusal
import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspCrypto
import dev.whsp.data.CacheFilter
import dev.whsp.data.CachedMessage
import dev.whsp.data.InboxEvent
import dev.whsp.data.InboxPage
import dev.whsp.data.InboxSource
import dev.whsp.data.LiveStatus
import dev.whsp.data.SessionState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** An inbox held in memory, sealed with real topic keys, paging [pageSize] at a time as the server and the cache do. */
class FakeInbox(private val pageSize: Int = 3) : InboxSource {
    override val status = MutableStateFlow(LiveStatus.Live)
    override val ready = MutableStateFlow(true)
    override val events = MutableSharedFlow<InboxEvent>(extraBufferCapacity = 64)

    override var foreground = false

    /** Messages on the server that a refresh (a push) brings. */
    private val incoming = mutableListOf<RelayMessage>()

    /** Every message held, newest first. */
    val held = mutableListOf<CachedMessage>()
    val pages = mutableListOf<Pair<CacheFilter, Long?>>()
    var deleteFails = false

    /** Pages fail to load while set: offline. */
    var pageFails = false

    /** A refresh is refused with this, while set: `update_required`, say. */
    var refreshFails: Exception? = null
    private var seq = 0L

    override suspend fun page(filter: CacheFilter, before: Long?): InboxPage {
        pages += filter to before
        if (pageFails) throw ServerRefusal(SERVER_ERROR, "server_error", "server_error")
        val below = held.filter { filter.matches(it.message) && (before == null || (it.message.seq ?: 0) < before) }
        return InboxPage(below.take(pageSize), more = below.size > pageSize)
    }

    override suspend fun get(ids: Collection<String>): List<CachedMessage> = held.filter { it.message.id in ids }

    override suspend fun markRead(ids: Collection<String>) {
        held.replaceAll { if (it.message.id in ids) it.copy(read = true) else it }
        events.emit(InboxEvent.Read(ids.toSet()))
    }

    override suspend fun delete(topicId: String, messageId: String) {
        if (deleteFails) throw ServerRefusal(SERVER_ERROR, "server_error", "server_error")
        held.removeAll { it.message.id == messageId }
        events.emit(InboxEvent.Removed(setOf(messageId), emptyMap()))
    }

    override suspend fun refresh(): List<RelayMessage> {
        refreshFails?.let { throw it }
        val added = incoming.toList()
        incoming.clear()
        added.forEach { held.add(0, CachedMessage(it, read = false)) }
        if (added.isNotEmpty()) events.emit(InboxEvent.Added(added))
        return added
    }

    /** A message published while the app is in the background: the next refresh brings it. */
    suspend fun publish(topic: TopicKeyPair, payload: NotificationPayload): RelayMessage = seal(topic, payload).also { incoming += it }

    /** Seals [payload] for [topic] and holds it as the newest message, as the server would have it. */
    suspend fun add(topic: TopicKeyPair, payload: NotificationPayload, read: Boolean = false): RelayMessage {
        val message = seal(topic, payload)
        held.add(0, CachedMessage(message, read))
        return message
    }

    /** A message arriving live: held, and told. */
    suspend fun arrive(topic: TopicKeyPair, payload: NotificationPayload): RelayMessage {
        val message = add(topic, payload)
        events.emit(InboxEvent.Added(listOf(message)))
        return message
    }

    private suspend fun seal(topic: TopicKeyPair, payload: NotificationPayload): RelayMessage {
        val n = ++seq
        return RelayMessage("m$n", topic.topicId, 1, WhspCrypto.seal(topic.publicKey, payload), BASE_MS + n * MINUTE, payload.priority, n)
    }

    companion object {
        const val BASE_MS = 1_800_000_000_000L
        const val MINUTE = 60_000L
        const val SERVER_ERROR = 500

        /** An unlocked session whose vault holds [topics], named by [names]. */
        fun unlocked(topics: List<TopicKeyPair>, names: List<String>, muted: Set<String> = emptySet()) = SessionState.Unlocked(
            "acct_test",
            "alice@example.com",
            TopicVault(
                updatedAtMs = 0,
                topics = topics.zip(names) { t, name ->
                    VaultTopic(
                        t.topicId,
                        name,
                        publicKey = t.publicKey,
                        privateKey = t.privateKey,
                        createdAtMs = 0,
                        muted =
                        t.topicId in muted,
                    )
                },
            ),
        )
    }
}
