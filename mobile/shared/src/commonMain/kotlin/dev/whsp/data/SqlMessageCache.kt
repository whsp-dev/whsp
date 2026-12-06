package dev.whsp.data

import app.cash.sqldelight.db.SqlDriver
import dev.whsp.cache.CacheDb
import dev.whsp.cache.Cached_message
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/**
 * [MessageCache] in SQLite through SQLDelight (`Cache.sq`), on [io] so the main thread never waits on the disk. [now] is the
 * server's time as the phone knows it ([ServerClock.now]), which expiry is judged by.
 */
class SqlMessageCache(driver: SqlDriver, private val io: CoroutineDispatcher = Dispatchers.IO, private val now: () -> Long = ServerClock()::now) :
    MessageCache {
    private val db = CacheDb(driver)
    private val queries = db.cacheQueries

    override suspend fun open(accountId: String): Long? = withContext(io) {
        db.transactionWithResult {
            val state = queries.state().executeAsOneOrNull()
            if (state?.account_id == accountId) {
                state.cursor
            } else {
                dropAll()
                queries.setAccount(accountId)
                null
            }
        }
    }

    override suspend fun clockOffset(): Long? = withContext(io) { queries.state().executeAsOneOrNull()?.clock_offset_ms }

    override suspend fun write(write: CacheWrite) = withContext(io) {
        db.transaction {
            write.page.forEach(::insert)
            write.changes.forEach { change ->
                when (change) {
                    is RelayMessage -> insert(change)
                    is RemovedEvent -> queries.deleteMessage(change.id)
                    is TopicRemovedEvent -> queries.deleteTopicBefore(change.topicId, change.seq)
                    else -> Unit
                }
            }
            write.cursor?.let { queries.setCursor(it) }
            write.clockOffsetMs?.let { queries.setClockOffset(it) }
            write.floor?.let { floor ->
                val now = queries.floors().executeAsList().firstOrNull { it.filter_key == floor.filter.key }?.seq
                queries.setFloor(floor.filter.key, if (now == null) floor.seq else minOf(now, floor.seq))
            }
        }
    }

    override suspend fun page(filter: CacheFilter, before: Long?, limit: Int): CachedPage = withContext(io) {
        val floors = queries.floors().executeAsList().associate { it.filter_key to it.seq }
        val floor = floorFor(floors, filter) ?: return@withContext CachedPage(emptyList(), null)
        val rows = queries.page(floor, before ?: Long.MAX_VALUE, filter.topic, filter.minPriority.toLong(), now(), limit.toLong()).executeAsList()
        CachedPage(rows.map { it.cached() }, floor)
    }

    override suspend fun get(ids: Collection<String>): List<CachedMessage> = withContext(io) {
        val now = now()
        ids.chunked(MAX_VARIABLES).flatMap { chunk -> queries.byIds(chunk, now).executeAsList().map { it.cached() } }
    }

    override suspend fun markRead(ids: Collection<String>) = withContext(io) {
        db.transaction { ids.chunked(MAX_VARIABLES).forEach { queries.markRead(it) } }
    }

    override suspend fun unreadCount(): Long = withContext(io) { queries.unreadCount(now()).executeAsOne() }

    override suspend fun expire(delete: Boolean): Expiry = withContext(io) {
        val now = now()
        db.transactionWithResult {
            val due = queries.dueIds(now).executeAsList().toSet()
            if (delete) queries.deleteDue(now - EXPIRY_GRACE_MS)
            Expiry(due, queries.nextExpiry(now).executeAsOne().next)
        }
    }

    override suspend fun clear() = withContext(io) {
        db.transaction {
            queries.clearMessages()
            queries.clearFloors()
            queries.setCursor(null)
        }
    }

    override suspend fun destroy() = withContext(io) { db.transaction { dropAll() } }

    private fun dropAll() {
        queries.clearMessages()
        queries.clearFloors()
        queries.clearState()
    }

    private fun insert(message: RelayMessage) {
        val seq = checkNotNull(message.seq)
        queries.insertMessage(
            message.id,
            message.topicId,
            message.version.toLong(),
            message.ciphertext,
            message.createdAtMs,
            message.priority.toLong(),
            seq,
            message.expiresAtMs,
        )
    }

    private fun Cached_message.cached() =
        CachedMessage(RelayMessage(id, topic_id, version.toInt(), ciphertext, created_at_ms, priority.toInt(), seq, expires_at_ms), read != 0L)

    private companion object {
        // SQLite's oldest limit on bound variables (999 before 3.32, which Android 8 has).
        const val MAX_VARIABLES = 500
    }
}
