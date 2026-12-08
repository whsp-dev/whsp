package dev.whsp.server

import dev.whsp.core.LiveEvent
import dev.whsp.core.MessagePage
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncPage
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.TopicRemovedEvent
import dev.whsp.core.WebhookPayload
import dev.whsp.core.WebhookPayloadException
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import dev.whsp.server.db.Message
import dev.whsp.server.db.Tombstone
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

/**
 * What the relay sends one live connection, in order: a topic's stored messages when it subscribes ([Replay]), or an account's
 * changes when it follows the account ([AccountReplay]), each change after ([Event]), and [TopicGone] when a followed topic is
 * unregistered. A connection turns them into frames (docs/PROTOCOL.md §3).
 */
sealed interface Delivery {
    /** The stored messages of [topicId] at the moment the subscription began, oldest first; live events follow. */
    class Replay(val topicId: String, val messages: List<RelayMessage>) : Delivery

    /**
     * The changes of [accountId] numbered after [after] up to [upTo], its newest when the connection began following it. They're
     * read a page at a time as they're sent ([RelayStore.changes]), never all at once; every live event that follows is numbered
     * past [upTo], so between them nothing is missed or sent twice.
     */
    class AccountReplay(val accountId: String, val after: Long, val upTo: Long) : Delivery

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
 *
 * Each account numbers its changes (docs/PROTOCOL.md §3, Sync): a stored message takes the next number, and so does each removal,
 * which leaves a tombstone kept for [maxTtlSeconds]. A client that holds a number (its cursor) asks for what came after it.
 *
 * Each message stored is handed to [onStored] (the push fan-out, which only queues it), after its live connections have it.
 *
 * A topic is sealed or webhook, fixed when it's registered (docs/PROTOCOL.md §1). A sealed topic takes envelopes its senders sealed
 * ([publish]); a webhook topic takes bodies posted to its URL ([publishWebhook]), which are sealed here with its public key and
 * then stored exactly as an envelope is. The server keeps only `SHA-256` of a webhook token. With [allowWebhooks] off, no webhook
 * topic is registered and none takes a message.
 *
 * Every account has the same caps (docs/PROTOCOL.md §3, `GET /v1/config`): [maxTopicsPerAccount] registered, [maxMessagesPerDay]
 * stored across its topics in a UTC day (none when null), each kept at most [maxTtlSeconds]. An account already over a cap the
 * operator lowered keeps what it has; it can't add more.
 */
class RelayStore(
    private val database: WhspDatabase,
    private val maxMessagesPerTopic: Int = 200,
    private val clock: Clock = Clock.System,
    private val maxTopicsPerAccount: Int = MAX_TOPICS_PER_ACCOUNT,
    private val maxTtlSeconds: Int = WhspProtocol.MAX_TTL_SECONDS,
    private val maxMessagesPerDay: Int? = null,
    private val allowWebhooks: Boolean = true,
    private val onStored: (Published) -> Unit = {},
) {
    private val q get() = database.q
    private val mutex = Mutex()
    private val sinks = HashMap<String, MutableSet<Sink>>()
    private val accountSinks = HashMap<String, MutableSet<Sink>>()

    /**
     * Registers [topicId] to [accountId] with the kind [registration] names. A webhook topic's `public_key` must be the key of
     * [topicId]; a new one gets its first token, which is never given again. Registering a topic the account holds with the same kind
     * changes nothing (and gives no token); with the other kind it's `409 wrong_topic_kind`.
     */
    suspend fun register(accountId: String, topicId: String, registration: TopicRegistration = TopicRegistration()): Registered {
        if (!WhspCrypto.isValidTopicId(topicId)) badRequest("bad_topic_id", "Invalid topic_id format")
        val webhook = when (registration.kind) {
            TopicKind.SEALED -> false
            TopicKind.WEBHOOK -> true
            else -> badRequest("bad_request", "kind is \"sealed\" or \"webhook\"")
        }
        val publicKey = if (webhook) webhookKey(topicId, registration.publicKey) else null
        val token = if (webhook) newWebhookToken() else null
        return mutex.withLock {
            database.db.transactionWithResult {
                val held = q.topicById(topicId).executeAsOneOrNull()
                when {
                    held?.account_id == accountId && held.kind != registration.kind -> {
                        conflict("wrong_topic_kind", "This topic is ${held.kind}: a topic's kind is fixed when it's made")
                    }
                    held?.account_id == accountId -> Registered(created = false)
                    held != null -> conflict("topic_taken", "Another account holds this topic id")
                    q.countTopicsForAccount(accountId).executeAsOne() >= maxTopicsPerAccount -> {
                        forbidden("topic_limit", "An account holds at most $maxTopicsPerAccount topics: remove one first", maxTopicsPerAccount)
                    }
                    else -> {
                        q.insertTopic(topicId, accountId, clock.nowMs(), registration.kind, publicKey, token?.let(::hashToken))
                        Registered(created = true, webhookToken = token)
                    }
                }
            }
        }
    }

    /** Gives a webhook topic [accountId] holds a new token, which it returns; the old one stops at once. */
    suspend fun rotateWebhookToken(accountId: String, topicId: String): String = mutex.withLock {
        val held = q.topicById(topicId).executeAsOneOrNull()
        if (held?.account_id != accountId) unknownTopic()
        if (held.kind != TopicKind.WEBHOOK) conflict("wrong_topic_kind", "A sealed topic has no webhook URL")
        val token = newWebhookToken()
        q.setWebhookToken(hashToken(token), topicId, accountId)
        token
    }

    /**
     * Seals [body] (sent as [contentType]) with the public key of the webhook topic whose token is [token] and stores it as [publish]
     * stores an envelope, with `via: webhook` in the payload. An unknown or replaced token, or any while webhooks are off, is
     * `404 unknown_topic`; a body that doesn't fit the shape is `400 bad_payload`. Nothing of the body is kept but the sealed copy.
     */
    suspend fun publishWebhook(token: String, body: ByteArray, contentType: String?): RelayMessage {
        if (body.size > WhspProtocol.MAX_WEBHOOK_BODY_BYTES) {
            throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "A webhook body is at most 32 KB")
        }
        val hash = hashToken(token)
        val topic = webhookTopic(hash)
        val message = try {
            WebhookPayload.parse(body, contentType, clock.nowMs())
        } catch (e: WebhookPayloadException) {
            badRequest("bad_payload", e.message.orEmpty())
        }
        val ttlSeconds = message.ttlSeconds ?: WhspProtocol.DEFAULT_TTL_SECONDS
        requireTtl(ttlSeconds)
        val ciphertext = WhspCrypto.seal(topic.public_key ?: unknownTopic(), message.payload)
        if (ciphertext.length > WhspProtocol.MAX_CIPHERTEXT_CHARS) {
            throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "The sealed message exceeds 64 KB")
        }
        val envelope = PublishEnvelope(ciphertext = ciphertext, ttlSeconds = ttlSeconds, priority = message.payload.priority)
        return mutex.withLock {
            // The token may have been replaced, or the topic removed, while the body was sealed.
            if (q.topicByWebhookToken(hash).executeAsOneOrNull()?.id != topic.id) unknownTopic()
            store(topic.id, topic.account_id, envelope)
        }
    }

    private suspend fun webhookTopic(hash: ByteArray) = mutex.withLock {
        q.topicByWebhookToken(hash).executeAsOneOrNull()?.takeIf { allowWebhooks } ?: unknownTopic()
    }

    /** [publicKey] when it's a `whsp_pub_` key whose topic id is [topicId], and webhooks are on. */
    private suspend fun webhookKey(topicId: String, publicKey: String?): String {
        if (!allowWebhooks) forbidden("webhooks_disabled", "This server doesn't make webhook topics")
        val derived = publicKey?.takeIf { it.startsWith(WhspProtocol.PUB_PREFIX) }?.let {
            try {
                WhspCrypto.deriveTopicIdFromPublic(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        if (derived != topicId) badRequest("bad_key", "A webhook topic sends public_key, the whsp_pub_ key whose topic id this is")
        return publicKey
    }

    private fun newWebhookToken(): String = WhspProtocol.HOOK_PREFIX + ServerCrypto.randomId(WEBHOOK_TOKEN_BYTES)

    private fun hashToken(token: String): ByteArray = ServerCrypto.sha256(token.encodeToByteArray())

    /**
     * Unregisters a topic [accountId] holds, which deletes its stored messages (`ON DELETE CASCADE`); its live connections are told
     * it's gone.
     */
    suspend fun unregister(accountId: String, topicId: String) {
        mutex.withLock {
            requireOwner(accountId, topicId)
            val seq = database.db.transactionWithResult {
                q.deleteTopic(topicId, accountId)
                tombstone(accountId, topicId, messageId = null)
            }
            sinks.remove(topicId)?.forEach { it.offer(Delivery.TopicGone(topicId)) }
            deliverToAccount(accountId, TopicRemovedEvent(topicId, seq))
        }
    }

    /**
     * Deletes [accountId] and everything it holds (`ON DELETE CASCADE`): its vault, sessions, topics, their messages and its
     * tombstones. Connections following its topics are told each one is gone; the account's own sockets close when its sessions
     * are revoked ([AuthService.deleteAccount]).
     */
    suspend fun deleteAccount(accountId: String) {
        mutex.withLock {
            val topics = database.db.transactionWithResult {
                q.topicsForAccount(accountId).executeAsList().also { q.deleteAccount(accountId) }
            }
            topics.forEach { topicId -> sinks.remove(topicId)?.forEach { it.offer(Delivery.TopicGone(topicId)) } }
            accountSinks.remove(accountId)
        }
    }

    /**
     * Stores a message on [topicId] for the account that holds it, kept for the lifetime [envelope] asks or this server's longest,
     * whichever is shorter (`expires_at_ms` says which), and counted against the account's day ([maxMessagesPerDay]).
     */
    suspend fun publish(topicId: String, envelope: PublishEnvelope): RelayMessage = mutex.withLock {
        requireTtl(envelope.ttlSeconds)
        val topic = q.topicById(topicId).executeAsOneOrNull() ?: unknownTopic()
        if (topic.kind != TopicKind.SEALED) conflict("wrong_topic_kind", "This is a webhook topic: post to its webhook URL instead")
        store(topicId, topic.account_id, envelope)
    }

    private fun requireTtl(ttlSeconds: Int) {
        if (ttlSeconds < WhspProtocol.MIN_TTL_SECONDS) badRequest("bad_ttl", "ttl_seconds must be at least ${WhspProtocol.MIN_TTL_SECONDS} (1 h)")
    }

    /** Stores [envelope] on [topicId] of [accountId] and tells whoever follows it; under the lock. */
    private fun store(topicId: String, accountId: String, envelope: PublishEnvelope): RelayMessage {
        val now = clock.nowMs()
        val expiresAtMs = now + minOf(envelope.ttlSeconds, maxTtlSeconds) * 1000L
        val message = RelayMessage(
            id = ServerCrypto.randomId(12),
            topicId = topicId,
            version = WhspProtocol.VERSION,
            ciphertext = envelope.ciphertext,
            createdAtMs = now,
            priority = envelope.priority.coerceIn(1, 5),
            expiresAtMs = expiresAtMs,
        )
        val (seq, pushedOut) = database.db.transactionWithResult {
            countToday(accountId, now)
            val seq = nextSeq(accountId)
            q.insertMessage(
                id = message.id,
                topic_id = topicId,
                version = message.version.toLong(),
                ciphertext = message.ciphertext,
                priority = message.priority.toLong(),
                created_at_ms = now,
                expires_at_ms = expiresAtMs,
                account_id = accountId,
                account_seq = seq,
            )
            val pushedOut = q.messagesBeyondNewest(topicId, maxMessagesPerTopic.toLong()).executeAsList().map { id ->
                q.deleteMessage(topicId, id)
                RemovedEvent(id, topicId, tombstone(accountId, topicId, id))
            }
            seq to pushedOut
        }
        deliver(topicId, accountId, message.copy(seq = seq))
        pushedOut.forEach { deliver(topicId, accountId, it) }
        onStored(Published(accountId, message, expiresAtMs))
        return message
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

    /**
     * Has [sink] follow every topic of [accountId], those it registers later included, in place of any topics it followed: it gets
     * the account's changes after [since] as one [Delivery.AccountReplay], then every change, each with its number. Following again
     * replays again from the new [since].
     */
    suspend fun followAccount(accountId: String, sink: Sink, since: Long) {
        mutex.withLock {
            val upTo = requireCursor(accountId, since)
            stopFollowingTopics(sink)
            accountSinks.getOrPut(accountId) { LinkedHashSet() }.add(sink)
            sink.offer(Delivery.AccountReplay(accountId, since, upTo))
        }
    }

    /** Stops [sink] following every topic and account, when its connection ends. */
    suspend fun unsubscribe(sink: Sink) {
        mutex.withLock {
            stopFollowingTopics(sink)
            accountSinks.values.forEach { it.remove(sink) }
            accountSinks.entries.removeAll { it.value.isEmpty() }
        }
    }

    /**
     * One page of [accountId]'s changes after [since] (`GET /v1/account/sync`): at most [limit] of them, oldest first, and the cursor
     * to ask from next. A cursor the account's tombstones no longer reach back to, or one it never gave, is `410 cursor_expired`.
     */
    suspend fun sync(accountId: String, since: Long, limit: Int): SyncPage = mutex.withLock {
        val upTo = requireCursor(accountId, since)
        readChanges(accountId, since, upTo, limit.coerceIn(1, WhspProtocol.MAX_SYNC_PAGE))
    }

    /**
     * One page of [accountId]'s stored messages numbered below [before] (all of them when null), newest first, at most [limit]
     * (clamped), only [topicId]'s when given (one the account holds) and only those of [minPriority] and above. With it, the account's
     * newest change number, read with the page, for the client to take deltas from.
     */
    suspend fun messages(accountId: String, before: Long?, limit: Int, topicId: String? = null, minPriority: Int = 1): MessagePage = mutex.withLock {
        val cursor = q.syncState(accountId).executeAsOne().sync_seq
        val below = before ?: Long.MAX_VALUE
        val size = limit.coerceIn(1, WhspProtocol.MAX_HISTORY_PAGE)
        val priority = minPriority.coerceIn(1, 5).toLong()
        val now = clock.nowMs()
        val fetch = size + 1L
        val rows = if (topicId == null) {
            q.historyPage(accountId, below, priority, now, fetch)
        } else {
            requireOwner(accountId, topicId)
            q.topicHistoryPage(topicId, below, priority, now, fetch)
        }.executeAsList()
        MessagePage(rows.take(size).map { it.toNumberedMessage() }, cursor = cursor, more = rows.size > size)
    }

    /** The page of [accountId]'s changes after [after], up to [upTo], that an account connection's replay sends next. */
    suspend fun changes(accountId: String, after: Long, upTo: Long, limit: Int): SyncPage = mutex.withLock {
        requireCursor(accountId, after)
        readChanges(accountId, after, upTo, limit)
    }

    suspend fun history(topicId: String, sinceId: String? = null): List<RelayMessage> = mutex.withLock {
        requireTopic(topicId)
        readSince(topicId, sinceId)
    }

    /** Deletes one stored message from a topic [accountId] holds; true when it existed. Its live connections are told. */
    suspend fun delete(accountId: String, topicId: String, messageId: String): Boolean = mutex.withLock {
        requireOwner(accountId, topicId)
        val seq = database.db.transactionWithResult {
            if (q.deleteMessage(topicId, messageId).value > 0) tombstone(accountId, topicId, messageId) else null
        }
        if (seq != null) deliver(topicId, accountId, RemovedEvent(messageId, topicId, seq))
        seq != null
    }

    /** Whether an account holds [topicId]. */
    suspend fun isRegistered(topicId: String): Boolean = mutex.withLock { q.topicOwner(topicId).executeAsOneOrNull() != null }

    /**
     * Deletes the messages whose time is up, each leaving a tombstone, and tells the connections following their topics; prunes the
     * tombstones kept longer than the longest lifetime, raising each account's floor past them.
     */
    suspend fun reap() {
        mutex.withLock {
            val now = clock.nowMs()
            val expired = database.db.transactionWithResult {
                val expired = q.expiredMessages(now).executeAsList().map {
                    Triple(it.topic_id, it.account_id, RemovedEvent(it.id, it.topic_id, tombstone(it.account_id, it.topic_id, it.id, now)))
                }
                q.deleteExpiredMessages(now)
                val keptSince = now - maxTtlSeconds * 1000L
                q.raisePrunedSeq(keptSince)
                q.deleteOldTombstones(keptSince)
                expired
            }
            expired.forEach { (topicId, accountId, event) -> deliver(topicId, accountId, event) }
        }
    }

    /**
     * Sends [event] (numbered) to the connections following [accountId], and without its number to those following [topicId]: a
     * topic's number in its account's changes would tell a topic's followers how busy the account's other topics are.
     */
    private fun deliver(topicId: String, accountId: String, event: LiveEvent) {
        val unnumbered = when (event) {
            is RelayMessage -> event.copy(seq = null)
            is RemovedEvent -> event.copy(seq = null)
            else -> event
        }
        sinks[topicId]?.forEach { it.offer(Delivery.Event(unnumbered)) }
        deliverToAccount(accountId, event)
    }

    private fun deliverToAccount(accountId: String, event: LiveEvent) {
        accountSinks[accountId]?.forEach { it.offer(Delivery.Event(event)) }
    }

    private fun stopFollowingTopics(sink: Sink) {
        sinks.values.forEach { it.remove(sink) }
        sinks.entries.removeAll { it.value.isEmpty() }
    }

    /** Takes [accountId]'s next change number; inside the transaction making the change. */
    private fun nextSeq(accountId: String): Long {
        q.bumpSyncSeq(accountId)
        return q.syncState(accountId).executeAsOne().sync_seq
    }

    /** Records that [messageId] (or, when null, the whole topic) left [accountId], under its next number, which it gives. */
    private fun tombstone(accountId: String, topicId: String, messageId: String?, now: Long = clock.nowMs()): Long {
        val seq = nextSeq(accountId)
        q.insertTombstone(accountId, seq, topicId, messageId, now)
        return seq
    }

    /**
     * [since] as a cursor of [accountId]'s: from its floor (what pruned tombstones reached) to its newest change, which it gives. Below
     * the floor a removal may have been forgotten; above the newest is a cursor this server never gave (another server's, or one from
     * before its database was replaced). Either way the client starts over.
     */
    private fun requireCursor(accountId: String, since: Long): Long {
        val state = q.syncState(accountId).executeAsOne()
        if (since < state.pruned_seq || since > state.sync_seq) {
            throw ApiException(HttpStatusCode.Gone, "cursor_expired", "This cursor is too old or not this server's: start over from the newest page")
        }
        return state.sync_seq
    }

    /** At most [limit] changes after [after] up to [upTo], oldest first: the messages still held and the tombstones, merged. */
    private fun readChanges(accountId: String, after: Long, upTo: Long, limit: Int): SyncPage {
        val fetch = limit + 1L
        val messages = q.syncMessages(accountId, after, upTo, clock.nowMs(), fetch).executeAsList().map { it.account_seq to it.toNumberedMessage() }
        val removals = q.syncTombstones(accountId, after, upTo, fetch).executeAsList().map { it.seq to it.toEvent() }
        val merged = (messages + removals).sortedBy { it.first }
        val page = merged.take(limit)
        val more = merged.size > limit
        return SyncPage(changes = page.map { it.second }, cursor = if (more) page.last().first else upTo, more = more)
    }

    /** The account holding [topicId], which must be registered. */
    private fun requireTopic(topicId: String): String = q.topicOwner(topicId).executeAsOneOrNull() ?: unknownTopic()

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
        expiresAtMs = expires_at_ms,
    )

    /** With its number, for the account's own routes ([readChanges], history pages). */
    private fun Message.toNumberedMessage() = toRelayMessage().copy(seq = account_seq)

    /**
     * Counts one more message for [accountId] in the UTC day of [now], or refuses it with `403 daily_limit` once the day has
     * [maxMessagesPerDay], with `Retry-After` until the next day starts. Inside the publishing transaction, so a refusal stores nothing.
     */
    private fun countToday(accountId: String, now: Long) {
        val day = now / MS_PER_DAY
        val stored = q.publishCount(accountId).executeAsOne()
        val sent = if (stored.publish_day == day) stored.publish_count else 0L
        maxMessagesPerDay?.let { cap ->
            if (sent >= cap) {
                val retryAfter = ((day + 1) * MS_PER_DAY - now + MS_PER_SECOND - 1) / MS_PER_SECOND
                forbidden(
                    "daily_limit",
                    "An account's topics take at most $cap messages a day (UTC): sending works again in $retryAfter s",
                    cap,
                    mapOf(HttpHeaders.RetryAfter to retryAfter.toString()),
                )
            }
        }
        q.setPublishCount(day, sent + 1, accountId)
    }

    private fun Tombstone.toEvent(): LiveEvent = message_id?.let { RemovedEvent(it, topic_id, seq) } ?: TopicRemovedEvent(topic_id, seq)

    companion object {
        const val MAX_TOPICS_PER_ACCOUNT = WhspProtocol.MAX_TOPICS_PER_ACCOUNT

        private const val WEBHOOK_TOKEN_BYTES = 32

        private const val MS_PER_SECOND = 1_000L
        private const val MS_PER_DAY = 86_400_000L
    }
}

/** What registering a topic did: [created] when it's new, and a new webhook topic's [webhookToken], the only time it's given. */
data class Registered(val created: Boolean, val webhookToken: String? = null)
