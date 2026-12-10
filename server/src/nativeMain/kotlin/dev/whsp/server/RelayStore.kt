package dev.whsp.server

import dev.whsp.core.AccountTopic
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
import dev.whsp.core.WebhookTemplate
import dev.whsp.core.WebhookTokenUpdate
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
 * which leaves a tombstone kept for the longest lifetime any plan has. A client that holds a number (its cursor) asks for what came after it.
 *
 * Each message stored is handed to [onStored] (the push fan-out, which only queues it), after its live connections have it.
 *
 * A topic is sealed or webhook, fixed when it's registered (docs/PROTOCOL.md §1). A sealed topic takes envelopes its senders sealed
 * ([publish]); a webhook topic takes bodies posted to its URL ([publishWebhook]), which are sealed here with its public key and
 * then stored exactly as an envelope is. The server keeps only `SHA-256` of a webhook token.
 *
 * Each account has its plan's caps ([Plans], docs/PROTOCOL.md §6): topics registered, messages stored across its topics in a UTC
 * day, and the longest each is kept. An account with more topics than its cap (a plan that ended, or a cap the operator lowered)
 * keeps them all, but only the oldest up to the cap take messages: the rest are paused (`403 topic_disabled`) until it's under the
 * cap again.
 */
class RelayStore(
    private val database: WhspDatabase,
    private val maxMessagesPerTopic: Int = 200,
    private val clock: Clock = Clock.System,
    private val plans: Plans = Plans(),
    private val onStored: (Published) -> Unit = {},
) {
    private val q get() = database.q
    private val mutex = Mutex()
    private val sinks = HashMap<String, MutableSet<Sink>>()
    private val accountSinks = HashMap<String, MutableSet<Sink>>()

    /**
     * Registers [topicId] to [accountId] with the kind [registration] names. A webhook topic's `public_key` must be the key of
     * [topicId], and it brings its token, which the client made and saved in its vault first, with that vault's revision: the server
     * keeps only the token's hash. Registering a topic the account holds with the same kind (and token) changes nothing, whatever
     * the revision, so a client may send it again whenever it isn't sure the server heard; with the other kind it's
     * `409 wrong_topic_kind`, with another token `409 webhook_token_differs`. The revision is checked only for a new topic.
     */
    suspend fun register(accountId: String, topicId: String, registration: TopicRegistration = TopicRegistration()): Registered {
        if (!WhspCrypto.isValidTopicId(topicId)) badRequest("bad_topic_id", "Invalid topic_id format")
        val webhook = when (registration.kind) {
            TopicKind.SEALED -> false
            TopicKind.WEBHOOK -> true
            else -> badRequest("bad_request", "kind is \"sealed\" or \"webhook\"")
        }
        val publicKey = if (webhook) webhookKey(topicId, registration.publicKey) else null
        val hash = if (webhook) webhookTokenHash(registration.webhookToken) else null
        return mutex.withLock {
            database.db.transactionWithResult {
                val held = q.topicById(topicId).executeAsOneOrNull()
                when {
                    held?.account_id == accountId && held.kind != registration.kind -> {
                        conflict("wrong_topic_kind", "This topic is ${held.kind}: a topic's kind is fixed when it's made")
                    }
                    held?.account_id == accountId -> {
                        if (hash != null && !hash.contentEquals(held.webhook_token_hash)) {
                            conflict("webhook_token_differs", "This webhook topic has another token: send the new one to its webhook-token route")
                        }
                        Registered(created = false)
                    }
                    held != null -> conflict("topic_taken", "Another account holds this topic id")
                    q.countTopicsForAccount(accountId).executeAsOne() >= plans.limitsFor(accountId).maxTopics -> {
                        val cap = plans.limitsFor(accountId).maxTopics
                        forbidden("topic_limit", "An account holds at most $cap topics: remove one first", cap)
                    }
                    else -> {
                        if (hash != null) {
                            requireVaultRevision(accountId, registration.vaultRevision)
                            requireTokenFree(hash, topicId)
                        }
                        q.insertTopic(topicId, accountId, clock.nowMs(), registration.kind, publicKey, hash)
                        Registered(created = true)
                    }
                }
            }
        }
    }

    /**
     * Makes [update]'s token the one of webhook topic [topicId], which [accountId] holds; the old one stops at once. Sending the
     * token it has already changes nothing, whatever the revision, so a client may send again whenever it isn't sure the server
     * heard; the revision is checked only for a token that would change.
     */
    suspend fun setWebhookToken(accountId: String, topicId: String, update: WebhookTokenUpdate) {
        val hash = webhookTokenHash(update.webhookToken)
        mutex.withLock {
            database.db.transaction {
                val held = q.topicById(topicId).executeAsOneOrNull()
                if (held?.account_id != accountId) unknownTopic()
                if (held.kind != TopicKind.WEBHOOK) conflict("wrong_topic_kind", "A sealed topic has no webhook URL")
                if (hash.contentEquals(held.webhook_token_hash)) return@transaction
                requireVaultRevision(accountId, update.vaultRevision)
                requireTokenFree(hash, topicId)
                q.setWebhookToken(hash, topicId, accountId)
            }
        }
    }

    /**
     * Every topic [accountId] holds, oldest first, with its kind, a webhook topic's token hash, and whether it's paused: past the plan's
     * topic cap, counted from the oldest (docs/PROTOCOL.md §4).
     */
    suspend fun topicList(accountId: String): List<AccountTopic> = mutex.withLock {
        val cap = plans.limitsFor(accountId).maxTopics
        q.topicListForAccount(accountId).executeAsList().mapIndexed { index, topic ->
            AccountTopic(topic.id, topic.kind, topic.webhook_token_hash?.let(ServerCrypto::encode), disabled = index >= cap)
        }
    }

    /**
     * Seals [body] (sent as [contentType], with ntfy's headers found by [header], or a service's JSON read by the template
     * [templateName] names, `400 bad_template` when there's none by that name) with the public key of the webhook topic whose token is [token] and stores it as [publish]
     * stores an envelope, with `via: webhook` in the payload. An unknown or replaced token is `404 unknown_topic`; a body that
     * doesn't fit the shape is `400 bad_payload`. Nothing of the body is kept but the sealed copy.
     */
    suspend fun publishWebhook(
        token: String,
        body: ByteArray,
        contentType: String?,
        templateName: String? = null,
        header: (String) -> String? = { null },
    ): RelayMessage {
        val template = templateName?.let {
            WebhookTemplate.named(it) ?: badRequest(
                "bad_template",
                "There's no webhook template \"$it\": use one of ${WebhookTemplate.entries.joinToString { t -> t.id }}",
            )
        }
        if (template == null && body.size > WhspProtocol.MAX_WEBHOOK_BODY_BYTES) {
            throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "A webhook body is at most 32 KB")
        }
        if (body.size > WhspProtocol.MAX_TEMPLATE_BODY_BYTES) {
            throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "A webhook body naming a template is at most 1 MB")
        }
        val hash = hashToken(token)
        val topic = webhookTopic(hash)
        val message = try {
            WebhookPayload.parse(body, contentType, clock.nowMs(), template, header)
        } catch (e: WebhookPayloadException) {
            badRequest("bad_payload", e.message.orEmpty())
        }
        val ttlSeconds = message.ttlSeconds ?: WhspProtocol.DEFAULT_TTL_SECONDS
        requireTtl(ttlSeconds)
        val ciphertext = WhspCrypto.seal(topic.public_key ?: unknownWebhook(), message.payload)
        if (ciphertext.length > WhspProtocol.MAX_CIPHERTEXT_CHARS) {
            throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "The sealed message exceeds 64 KB")
        }
        val envelope = PublishEnvelope(ciphertext = ciphertext, ttlSeconds = ttlSeconds, priority = message.payload.priority)
        return mutex.withLock {
            // The token may have been replaced, or the topic removed, while the body was sealed.
            if (q.topicByWebhookToken(hash).executeAsOneOrNull()?.id != topic.id) unknownWebhook()
            store(topic.id, topic.account_id, envelope)
        }
    }

    private suspend fun webhookTopic(hash: ByteArray) = mutex.withLock {
        q.topicByWebhookToken(hash).executeAsOneOrNull() ?: unknownWebhook()
    }

    /**
     * [publicKey] when it's a `whsp_pub_` key, a point on P-256 (or every post would fail to seal), whose topic id is [topicId].
     */
    private suspend fun webhookKey(topicId: String, publicKey: String?): String {
        val derived = publicKey?.takeIf { WhspCrypto.isValidPublicKey(it) }?.let { WhspCrypto.deriveTopicIdFromPublic(it) }
        if (publicKey == null || derived != topicId) badRequest("bad_key", "A webhook topic sends public_key, the whsp_pub_ key whose topic id this is")
        return publicKey
    }

    /** The hash the server keeps of [token], when it's a webhook token the way clients make them. */
    private fun webhookTokenHash(token: String?): ByteArray {
        if (token == null || !WhspCrypto.isValidWebhookToken(token)) {
            badRequest("bad_webhook_token", "webhook_token is whsp_hook_ and 32 random bytes in Base64URL, made by the client")
        }
        return hashToken(token)
    }

    /**
     * A token is set only from the account's newest vault: one read from an older vault (a device that hasn't seen another's newer
     * token) would put back a URL that was replaced.
     */
    private fun requireVaultRevision(accountId: String, revision: Long?) {
        if (revision == null) badRequest("bad_request", "A webhook token comes with vault_revision, the revision of the vault it was read from")
        val current = q.vaultByAccount(accountId).executeAsOneOrNull()?.revision
        if (current != revision) conflict("vault_conflict", "The vault changed since revision $revision: read it again and send the token it holds")
    }

    /** Two topics can't share a token: each URL names one topic. */
    private fun requireTokenFree(hash: ByteArray, topicId: String) {
        val holder = q.topicByWebhookToken(hash).executeAsOneOrNull()?.id
        if (holder != null && holder != topicId) conflict("webhook_token_taken", "Another topic has this webhook token: make a new one")
    }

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
     * tombstones. Its payments and Stripe subscriptions stay for the admin, marked as a deleted account's: the server can't cancel
     * a subscription, so one still billing shows on the admin's list. Connections following its topics are told each one is gone;
     * the account's own sockets close when its sessions are revoked ([AuthService.deleteAccount]).
     */
    suspend fun deleteAccount(accountId: String) {
        mutex.withLock {
            val topics = database.db.transactionWithResult {
                q.markPaymentsAccountDeleted(accountId)
                q.markSubscriptionsAccountDeleted(accountId)
                q.topicsForAccount(accountId).executeAsList().also { q.deleteAccount(accountId) }
            }
            topics.forEach { topicId -> sinks.remove(topicId)?.forEach { it.offer(Delivery.TopicGone(topicId)) } }
            accountSinks.remove(accountId)
        }
    }

    /**
     * Stores a message on [topicId] for the account that holds it, kept for the lifetime [envelope] asks or this server's longest,
     * whichever is shorter (`expires_at_ms` says which), and counted against the account's day (its plan's daily cap).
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

    /**
     * Stores [envelope] on [topicId] of [accountId] and tells whoever follows it; under the lock. Every way of sending comes here, so
     * a paused topic ([requireActive]) and the daily cap refuse each of them, before anything is stored.
     */
    private fun store(topicId: String, accountId: String, envelope: PublishEnvelope): RelayMessage {
        val now = clock.nowMs()
        val limits = plans.limitsFor(accountId)
        val expiresAtMs = now + minOf(envelope.ttlSeconds, limits.maxTtlSeconds) * 1000L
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
            requireActive(topicId, accountId, limits.maxTopics)
            countToday(accountId, now, limits.dailyMessages)
            q.countPublishHour(accountId, now / MS_PER_HOUR)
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
                val keptSince = now - plans.longestTtlSeconds * 1000L
                q.raisePrunedSeq(keptSince)
                q.deleteOldTombstones(keptSince)
                q.deleteOldPublishHours(now / MS_PER_HOUR - PUBLISH_HOURS_KEPT)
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

    /** A webhook URL no topic has: never made, replaced by a new one, or its topic deleted. */
    private fun unknownWebhook(): Nothing = notFound(
        "unknown_topic",
        "No topic has this webhook URL: it may have been replaced by a new one or its topic deleted",
    )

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
     * Refuses a message for [topicId] with `403 topic_disabled` when [accountId] holds more than [cap] topics and this one isn't among
     * the [cap] oldest: it's paused until the account is under its plan's cap again (Pro, or another topic removed).
     */
    private fun requireActive(topicId: String, accountId: String, cap: Int) {
        if (q.countTopicsForAccount(accountId).executeAsOne() <= cap) return
        if (q.topicsOlderThan(topicId).executeAsOne() < cap) return
        forbidden(
            "topic_disabled",
            "This topic is paused: the account's plan takes messages on its $cap oldest topics. Upgrade, or remove a topic, to turn it back on",
            cap,
        )
    }

    /** How many messages [accountId]'s topics took in the UTC day of [now], as the daily cap counts them. */
    suspend fun messagesToday(accountId: String, now: Long = clock.nowMs()): Int = mutex.withLock {
        val stored = q.publishCount(accountId).executeAsOne()
        if (stored.publish_day == now / MS_PER_DAY) stored.publish_count.toInt() else 0
    }

    /**
     * Counts one more message for [accountId] in the UTC day of [now], or refuses it with `403 daily_limit` once the day has
     * [cap] (none when null), with `Retry-After` until the next day starts. Inside the publishing transaction, so a refusal stores nothing.
     */
    private fun countToday(accountId: String, now: Long, cap: Int?) {
        val day = now / MS_PER_DAY
        val stored = q.publishCount(accountId).executeAsOne()
        val sent = if (stored.publish_day == day) stored.publish_count else 0L
        if (cap != null) {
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

        private const val MS_PER_SECOND = 1_000L
        private const val MS_PER_DAY = 86_400_000L
        const val MS_PER_HOUR = 3_600_000L

        /** How many hours of message counts are kept for the admin: 30 days. */
        const val PUBLISH_HOURS_KEPT = 30 * 24L
    }
}

/** What registering a topic did: [created] when it's new. */
data class Registered(val created: Boolean)
