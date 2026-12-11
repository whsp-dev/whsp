package dev.whsp.data

import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
import dev.whsp.core.LiveEvent
import dev.whsp.core.MessagePage
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val log = WhspLog.logger(LogTag.SYNC)

/** How many messages a page holds, from the cache or the server (docs/MOBILE.md, decision 10). */
const val PAGE_SIZE = 50

/**
 * Keeps the [cache] in step with what the server holds for the open account (docs/MOBILE.md, A3): an empty cache starts from the
 * newest page of history, never the whole of it; after that only changes are fetched, from the cursor. While the app is in the
 * foreground ([foreground]) the account socket streams them live, reconnecting with backoff after a drop; [refresh] fetches them
 * once over HTTP (a push, A6). Older pages come from the cache as far as it's complete, then from the server ([page]).
 *
 * Writes are applied one at a time and never move the cursor back, so a change is never applied twice or out of order. A removal
 * seen since the app started is remembered, so a history page read while it happened can't bring the message back. A refused
 * token locks the session; an expired cursor drops the cache and starts over.
 *
 * A message's time to live is kept here too, connected or not (docs/PROTOCOL.md §3, Sync, Expiry on the client): judged by the
 * server's time ([clock], measured from its answers and kept with the cache), a message leaves the lists when it falls due, as a
 * removal would, and the cache deletes it a day later unless the server removed it first, though never by the clock while the
 * socket is live: the removal is on its way, and the offset, measured only on HTTP answers, may be stale after the phone's clock
 * jumped. A timer wakes for the next one due, and the cache is checked again each time the app comes to the foreground.
 */
class InboxSync(
    private val feed: AccountFeed,
    private val cache: MessageCache,
    private val session: AccountSession,
    private val scope: CoroutineScope,
    private val retry: (attempt: Int) -> Duration = ::backoff,
    private val clock: ServerClock = ServerClock(),
    private val updateRequired: () -> Unit = {},
    /** Topics the relay said left the account, for the topics to check against a fresh vault ([Topics.topicsSuspected]). */
    private val topicsSuspected: (Set<String>) -> Unit = {},
    /** The cache started over (the cursor expired), so a topic's leaving may have been missed ([Topics.checkTopics]). */
    private val startedOver: () -> Unit = {},
) : InboxSource {
    private val mutableStatus = MutableStateFlow(LiveStatus.Paused)
    override val status: StateFlow<LiveStatus> = mutableStatus.asStateFlow()

    private val mutableEvents = MutableSharedFlow<InboxEvent>(extraBufferCapacity = EVENT_BUFFER)
    override val events: SharedFlow<InboxEvent> = mutableEvents.asSharedFlow()

    private val mutableReady = MutableStateFlow(false)

    override val ready: StateFlow<Boolean> = mutableReady.asStateFlow()

    private val foregroundState = MutableStateFlow(false)
    private val writes = Mutex()
    private var accountId: String? = null
    private var cursor: Long? = null
    private val removedIds = mutableSetOf<String>()
    private val removedTopics = mutableMapOf<String, Long>()

    /**
     * Topics not in the vault that a fetch of it was asked for since the socket last dropped: after a drop it's asked again for those
     * still unknown, so a vault fetch that failed is tried again, yet never once per message.
     */
    private val vaultAskedFor = mutableSetOf<String>()
    private var expiryTimer: Job? = null
    private var expiryAt: Long? = null

    /** The clock offset last written to the cache; each answer's differs by a few milliseconds, which isn't worth a write. */
    private var savedOffset: Long? = null

    init {
        scope.launch { followWhileShown() }
    }

    /** Whether the app is showing: the socket follows the account only then. */
    override var foreground: Boolean
        get() = foregroundState.value
        set(value) {
            foregroundState.value = value
        }

    /**
     * Fetches what changed since the cursor over HTTP, once, and gives the messages it added (none when the cache was filled
     * afresh: that's history, not news). A refusal or no connection is thrown, for the caller to say.
     */
    override suspend fun refresh(): List<RelayMessage> {
        val account = session.account ?: return emptyList()
        val added = mutableListOf<RelayMessage>()
        try {
            val since = prepare(account)
            feed.sync(account.token, since).collect { page ->
                added += apply(account.accountId, page.changes, page.cursor).filterIsInstance<RelayMessage>().filter { !isDue(it) }
            }
        } catch (e: ServerRefusal) {
            if (!refused(e)) throw e
            if (e.code == ErrorCode.CURSOR_EXPIRED) return refresh()
            // The token's gone, and the session locked: nothing more to fetch.
        }
        return added
    }

    /** From the cache as far as it's known to be complete, then from the server, whose answer is cached for next time. */
    override suspend fun page(filter: CacheFilter, before: Long?): InboxPage {
        val account = session.account ?: throw ServerRefusal(UNAUTHORIZED, ErrorCode.INVALID_TOKEN, ErrorCode.INVALID_TOKEN)
        // One more than a page says whether there's anything after it.
        val cached = cache.page(filter, before, PAGE_SIZE + 1)
        val floor = cached.floor
        return when {
            cached.messages.size > PAGE_SIZE -> InboxPage(cached.messages.take(PAGE_SIZE), more = true)
            floor == 0L -> InboxPage(cached.messages, more = false)
            // A whole page cached: the server is asked for what's below it only when the reader gets there.
            cached.messages.size == PAGE_SIZE -> InboxPage(cached.messages, more = true)
            else -> pageFromServer(account, filter, before, cached)
        }
    }

    override suspend fun markRead(ids: Collection<String>) {
        if (ids.isEmpty()) return
        cache.markRead(ids)
        mutableEvents.emit(InboxEvent.Read(ids.toSet()))
    }

    override suspend fun get(ids: Collection<String>): List<CachedMessage> = cache.get(ids).filter { !isGone(it.message) }

    override suspend fun delete(topicId: String, messageId: String) {
        val account = session.account ?: throw ServerRefusal(UNAUTHORIZED, ErrorCode.INVALID_TOKEN, ErrorCode.INVALID_TOKEN)
        try {
            feed.delete(account.token, topicId, messageId)
        } catch (e: ServerRefusal) {
            refused(e)
            throw e
        }
        // Gone either way (deleted now, or before): drop it here at once rather than wait for the socket to say so.
        writes.withLock {
            if (accountId != account.accountId) return@withLock
            val removed = RemovedEvent(messageId, topicId)
            cache.write(CacheWrite(changes = listOf(removed)))
            tell(listOf(removed))
        }
    }

    private suspend fun pageFromServer(account: OpenAccount, filter: CacheFilter, before: Long?, cached: CachedPage): InboxPage {
        val floor = cached.floor
        // Below the floor the cache may have gaps: what's older comes from the server, from the floor down.
        val below = if (floor == null || (before != null && before < floor)) before else floor
        val page = try {
            feed.history(account.token, below, PAGE_SIZE, filter)
        } catch (e: ServerRefusal) {
            // A topic the account no longer holds on the server, or one deleted elsewhere that this vault still has: say so.
            if (e.code == ErrorCode.UNKNOWN_TOPIC) filter.topic?.let { topicsSuspected(setOf(it)) }
            refused(e)
            throw e
        }
        val kept = page.messages.filter { !isGone(it) && !isDue(it) }
        // The page joins what's complete only when it starts where that ends.
        val joins = floor != null && below == floor
        writes.withLock {
            if (accountId != account.accountId) return@withLock
            cache.write(CacheWrite(page = kept, floor = if (joins) CacheFloor(filter, floorOf(page)) else null, clockOffsetMs = offsetToSave()))
            askForVault(kept)
            arm(kept)
        }
        val read = cache.get(kept.map { it.id }).associate { it.message.id to it.read }
        return InboxPage(cached.messages + kept.map { CachedMessage(it, read[it.id] ?: false) }, page.more)
    }

    /** Opens the account's cache and gives its cursor, filling an empty cache with the newest page first. */
    private suspend fun prepare(account: OpenAccount): Long = writes.withLock {
        if (accountId != account.accountId) {
            accountId = account.accountId
            cursor = null
            removedIds.clear()
            removedTopics.clear()
            vaultAskedFor.clear()
            savedOffset = null
            disarm()
            mutableReady.value = false
        }
        cursor?.let { return@withLock it }
        val stored = cache.open(account.accountId)
        if (stored != null) clock.restore(cache.clockOffset())
        val start = stored ?: firstPage(account)
        cursor = start
        expireDue()
        mutableReady.value = true
        mutableEvents.tryEmit(InboxEvent.Reset)
        start
    }

    private suspend fun firstPage(account: OpenAccount): Long {
        val page = feed.history(account.token, null, PAGE_SIZE, CacheFilter.Everything)
        cache.write(
            CacheWrite(
                page = page.messages,
                cursor = page.cursor,
                floor = CacheFloor(CacheFilter.Everything, floorOf(page)),
                clockOffsetMs = offsetToSave(),
            ),
        )
        askForVault(page.messages.filter { !isDue(it) })
        return page.cursor
    }

    /** Applies [changes] up to [next], skipping what the cursor has passed, and tells the lists. Gives what it applied. */
    private suspend fun apply(account: String, changes: List<LiveEvent>, next: Long): List<LiveEvent> = writes.withLock {
        val now = cursor ?: return@withLock emptyList()
        if (accountId != account || next <= now) return@withLock emptyList()
        val fresh = changes.filter { (seqOf(it) ?: Long.MAX_VALUE) > now }
        cache.write(CacheWrite(changes = fresh, cursor = next, clockOffsetMs = offsetToSave()))
        cursor = next
        tell(fresh)
        arm(fresh.filterIsInstance<RelayMessage>())
        fresh
    }

    private suspend fun tell(changes: List<LiveEvent>) {
        // One already due (it ran out on its way, or the server's clock is ahead of the last answer's) is stored but never shown.
        val added = changes.filterIsInstance<RelayMessage>().filter { !isDue(it) }
        val ids = changes.filterIsInstance<RemovedEvent>().map { it.id }.toSet()
        val topics = changes.filterIsInstance<TopicRemovedEvent>().associate { it.topicId to it.seq }
        removedIds += ids
        removedTopics += topics
        if (added.isNotEmpty()) mutableEvents.emit(InboxEvent.Added(added))
        if (ids.isNotEmpty() || topics.isNotEmpty()) mutableEvents.emit(InboxEvent.Removed(ids, topics))
        if (topics.isNotEmpty()) topicsSuspected(topics.keys)
        askForVault(added)
    }

    /**
     * A message of a topic this phone's vault doesn't have means the vault changed (a topic made elsewhere arrives before the vault
     * that names it): fetch it again, once per topic until the socket drops, apart from the socket so it never holds it up. Runs
     * under [writes], for the live changes and for history pages alike.
     */
    private fun askForVault(added: List<RelayMessage>) {
        val known = (session.state.value as? SessionState.Unlocked)?.vault?.topics?.map { it.topicId }?.toSet() ?: return
        val unknown = added.map { it.topicId }.filter { it !in known && vaultAskedFor.add(it) }
        if (unknown.isNotEmpty()) scope.launch { session.refreshVault() }
    }

    /**
     * Tells the lists which messages fell due (deleting those past the grace) and wakes again for the next one. Runs under [writes],
     * once the account's cache is open.
     */
    private suspend fun expireDue() {
        if (cursor == null) return
        val expiry = cache.expire(delete = mutableStatus.value != LiveStatus.Live)
        val fresh = expiry.due - removedIds
        removedIds += fresh
        if (fresh.isNotEmpty()) mutableEvents.emit(InboxEvent.Removed(fresh, emptyMap()))
        disarm()
        expiry.next?.let(::schedule)
    }

    /** New messages may fall due before the timer wakes: wake for the soonest of them instead. Runs under [writes]. */
    private fun arm(messages: List<RelayMessage>) {
        val soonest = messages.mapNotNull { it.expiresAtMs }.filter { it > clock.now() }.minOrNull() ?: return
        if (expiryAt.let { it == null || soonest < it }) schedule(soonest)
    }

    private fun schedule(at: Long) {
        expiryTimer?.cancel()
        expiryAt = at
        val account = accountId
        expiryTimer = scope.launch {
            delay((at - clock.now()).coerceAtLeast(0))
            writes.withLock {
                if (accountId != account) return@withLock
                // This timer has fired: expireDue arms the next one rather than cancelling the one running it.
                expiryTimer = null
                expireDue()
            }
        }
    }

    private fun disarm() {
        expiryTimer?.cancel()
        expiryTimer = null
        expiryAt = null
    }

    /** The measured offset when it has moved a second or more from the one written, else null (nothing to write). Under [writes]. */
    private fun offsetToSave(): Long? {
        val offset = clock.offsetMs ?: return null
        if (savedOffset.let { it != null && abs(offset - it) < OFFSET_SAVE_STEP_MS }) return null
        savedOffset = offset
        return offset
    }

    private fun isDue(message: RelayMessage): Boolean = message.expiresAtMs.let { it != null && it <= clock.now() }

    private fun isGone(message: RelayMessage): Boolean {
        if (message.id in removedIds) return true
        val left = removedTopics[message.topicId] ?: return false
        return (message.seq ?: 0) < left
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followWhileShown() {
        combine(session.state.map { (it as? SessionState.Unlocked)?.accountId }.distinctUntilChanged(), foregroundState) { id, shown ->
            id.takeIf { shown }
        }.distinctUntilChanged().collectLatest { id ->
            if (id == null) {
                mutableStatus.value = LiveStatus.Paused
                if (session.state.value !is SessionState.Unlocked) forgetAccount()
            } else {
                follow()
            }
        }
    }

    private suspend fun forgetAccount() = writes.withLock {
        disarm()
        accountId = null
        cursor = null
        mutableReady.value = false
    }

    /** Follows the account until cancelled: reconnecting after each drop, waiting longer each time until it's live again. */
    private suspend fun follow() {
        // Back in the foreground: what fell due while the phone slept (the timer may have slept too) goes now.
        writes.withLock { expireDue() }
        var attempt = 0
        while (true) {
            val account = session.account ?: return
            mutableStatus.value = LiveStatus.Connecting
            try {
                feed.follow(account.token, prepare(account)).collect { event ->
                    if (event.event is SyncedEvent) {
                        mutableStatus.value = LiveStatus.Live
                        attempt = 0
                    } else {
                        apply(account.accountId, listOf(event.event), event.cursor)
                    }
                }
            } catch (e: ServerRefusal) {
                if (e.code == ErrorCode.UPDATE_REQUIRED) {
                    // Too old for the server: the Update screen takes over, and nothing is followed until the app is updated.
                    log.i { "following the account stopped: this version is too old for the server" }
                    updateRequired()
                    mutableStatus.value = LiveStatus.Offline
                    return
                }
                if (refused(e) && e.code == ErrorCode.INVALID_TOKEN) {
                    log.i { "following the account stopped: the token is no longer accepted" }
                    mutableStatus.value = LiveStatus.Offline
                    return
                }
                // An expired cursor starts over at once; any other refusal waits like a drop.
                if (e.code == ErrorCode.CURSOR_EXPIRED) {
                    log.i { "the cursor expired: the cache starts over" }
                    forgetVaultAsks()
                    continue
                }
                log.w(e) { "following the account was refused" }
            } catch (e: Unreachable) {
                // Dropped or never connected: wait, then try again from the cursor.
                log.i(e) { "following the account: dropped or never connected" }
            }
            forgetVaultAsks()
            mutableStatus.value = LiveStatus.Offline
            val wait = retry(attempt++)
            log.d { "reconnecting in $wait (attempt $attempt)" }
            delay(wait)
        }
    }

    private suspend fun forgetVaultAsks() = writes.withLock { vaultAskedFor.clear() }

    /** Handles the refusals that change what's held: a token gone (lock), a cursor gone (start over). True if it was one. */
    private suspend fun refused(e: ServerRefusal): Boolean = when (e.code) {
        ErrorCode.INVALID_TOKEN -> {
            session.refused(e)
            true
        }
        ErrorCode.CURSOR_EXPIRED -> {
            log.i { "the cursor expired: dropping the cache" }
            startedOver()
            writes.withLock {
                cache.clear()
                cursor = null
                savedOffset = null
                disarm()
                mutableReady.value = false
            }
            true
        }
        else -> false
    }

    private companion object {
        const val EVENT_BUFFER = 64
        const val OFFSET_SAVE_STEP_MS = 1_000L
        const val UNAUTHORIZED = 401
    }
}

/** The floor a history page leaves: its last message's seq when older ones are left, else 0 (the whole history is held). */
private fun floorOf(page: MessagePage): Long = if (page.more) page.messages.lastOrNull()?.seq ?: 0 else 0

private fun seqOf(change: LiveEvent): Long? = when (change) {
    is RelayMessage -> change.seq
    is RemovedEvent -> change.seq
    is TopicRemovedEvent -> change.seq
    else -> null
}

/** 1 s, 2 s, 4 s … up to a minute between attempts to reconnect. */
private fun backoff(attempt: Int): Duration = minOf(1.seconds * (1 shl minOf(attempt, MAX_DOUBLINGS)), 1.minutes)

private const val MAX_DOUBLINGS = 6
