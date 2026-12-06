package dev.whsp.data

import androidx.compose.runtime.Immutable
import dev.whsp.core.LiveEvent
import dev.whsp.core.RelayMessage

/** The filters the server applies to history (docs/PROTOCOL.md §3, History): one [topic] or all, and the lowest priority shown. */
@Immutable
data class CacheFilter(val topic: String? = null, val minPriority: Int = 1) {
    /** The key this filter's floor is kept under. */
    val key: String get() = "${topic.orEmpty()}:$minPriority"

    fun matches(message: RelayMessage): Boolean = (topic == null || message.topicId == topic) && message.priority >= minPriority

    companion object {
        val Everything = CacheFilter()
    }
}

/** Every message matching [filter] numbered [seq] and up is held: a history page reached down to it. */
data class CacheFloor(val filter: CacheFilter, val seq: Long)

/**
 * One write, applied whole or not at all: a history [page] kept as it came, the account's [changes] applied in order (`message`,
 * `removed`, `topic_removed`; others are skipped), the [cursor] once applied, how far down a list is now complete ([floor]), and
 * the clock offset an answer measured ([clockOffsetMs], [ServerClock]).
 */
data class CacheWrite(
    val page: List<RelayMessage> = emptyList(),
    val changes: List<LiveEvent> = emptyList(),
    val cursor: Long? = null,
    val floor: CacheFloor? = null,
    val clockOffsetMs: Long? = null,
)

/** What [MessageCache.expire] found: the ids of every message due (deleted or only hidden), and when the next one falls due. */
data class Expiry(val due: Set<String>, val next: Long?)

/** A message as the cache holds it, and whether it was read on this phone. */
@Immutable
data class CachedMessage(val message: RelayMessage, val read: Boolean)

/** Cached messages, newest first, and the lowest seq they're complete down to: below [floor], ask the server. */
data class CachedPage(val messages: List<CachedMessage>, val floor: Long?)

/**
 * What the phone keeps between launches, as the web's `MessageCache` (web/src/lib/app/cache.ts): the account's messages exactly as
 * the server sent them, the cursor, how far down each list is complete, and the read state, which never leaves the phone.
 *
 * A message whose `expires_at_ms` is due by the cache's clock (the server's time, [ServerClock]) is never read back: not in a page, a
 * lookup or the unread count. It stays stored, hidden, until the server removes it or [expire] finds it a day past due
 * (docs/PROTOCOL.md §3, Sync, Expiry on the client), so a phone clock set forward can't destroy what the server still holds.
 */
interface MessageCache {
    /** Opens [accountId]'s cache and gives its cursor; null when nothing is cached. Another account's cache is dropped first. */
    suspend fun open(accountId: String): Long?

    /** The clock offset kept from the last answer that measured one; null when none was. */
    suspend fun clockOffset(): Long?

    suspend fun write(write: CacheWrite)

    /** Up to [limit] messages matching [filter] numbered below [before] (the newest when null), newest first. */
    suspend fun page(filter: CacheFilter, before: Long?, limit: Int): CachedPage

    /** The messages with these ids that are still held, in no particular order. */
    suspend fun get(ids: Collection<String>): List<CachedMessage>

    suspend fun markRead(ids: Collection<String>)

    suspend fun unreadCount(): Long

    /** Says which messages are due and when the next one is, deleting those due for [EXPIRY_GRACE_MS] or more if [delete]. */
    suspend fun expire(delete: Boolean = true): Expiry

    /** Drops everything cached and the cursor, keeping the account: a cursor the server can't serve. */
    suspend fun clear()

    /** Drops everything, the account too: signing out. */
    suspend fun destroy()
}

/** How far down [filter]'s list is complete: what was read for it, or for everything, whichever reaches further. */
internal fun floorFor(floors: Map<String, Long>, filter: CacheFilter): Long? {
    val all = floors[CacheFilter.Everything.key]
    val own = floors[filter.key]
    return when {
        all == null -> own
        own == null -> all
        else -> minOf(all, own)
    }
}
