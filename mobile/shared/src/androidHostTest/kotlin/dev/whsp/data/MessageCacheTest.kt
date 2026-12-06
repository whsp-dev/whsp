package dev.whsp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.whsp.cache.CacheDb
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** When the tests' messages are sent; their clocks start here. */
const val SENT_MS = 1_800_000_000_000L
const val HOUR_MS = 3_600_000L

fun message(seq: Long, topic: String = "ta", priority: Int = 3, expiresAtMs: Long? = null) =
    RelayMessage("m$seq", topic, 1, "sealed-$seq", SENT_MS + seq, priority, seq, expiresAtMs)

/** A cache in a database of its own in memory, gone when the driver closes, judging expiry by [now]. */
fun memoryCache(now: () -> Long = { SENT_MS }): Pair<SqlMessageCache, JdbcSqliteDriver> {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    CacheDb.Schema.create(driver)
    return SqlMessageCache(driver, Dispatchers.Unconfined, now) to driver
}

/** What [driver] stores, due or not: a cache whose clock is long before any message runs out. */
fun stored(driver: JdbcSqliteDriver, ids: List<String>) = runBlocking { SqlMessageCache(driver, Dispatchers.Unconfined) { 0L }.get(ids) }

/** What every cache does (web/src/lib/app/cacheContract.ts), on the app's SQLite cache. */
class MessageCacheTest {
    private var now = SENT_MS
    private val made = memoryCache { now }
    private val cache = made.first

    @AfterTest
    fun close() = made.second.close()

    private fun CachedPage.seqs() = messages.map { it.message.seq }

    @Test
    fun `a new cache has no cursor and knows nothing to be complete`() = runTest {
        assertNull(cache.open("a1"))
        assertEquals(CachedPage(emptyList(), null), cache.page(CacheFilter.Everything, null, 50))
    }

    @Test
    fun `a first page and its cursor come back newest first after opening again`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(5), message(3), message(2)), cursor = 6, floor = CacheFloor(CacheFilter.Everything, 2)))
        assertEquals(6, cache.open("a1"))
        val page = cache.page(CacheFilter.Everything, null, 50)
        assertEquals(listOf<Long?>(5, 3, 2), page.seqs())
        assertEquals(2, page.floor)
        // Kept exactly as the server sent it.
        assertEquals(message(5), page.messages[0].message)
    }

    @Test
    fun `another account opening the cache drops what the first one kept`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(1)), cursor = 1, floor = CacheFloor(CacheFilter.Everything, 0)))
        assertNull(cache.open("a2"))
        assertEquals(emptyList(), cache.get(listOf("m1")))
    }

    @Test
    fun `changes apply in order and move the cursor`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(2, "tb"), message(1)), cursor = 2, floor = CacheFloor(CacheFilter.Everything, 0)))
        cache.write(
            CacheWrite(
                changes = listOf(
                    message(3),
                    message(4, "tb"),
                    RemovedEvent("m3", "ta", 5),
                    RemovedEvent("never-had", "ta", 6),
                    TopicRemovedEvent("tb", 7),
                    message(8, "tb"),
                ),
                cursor = 8,
            ),
        )
        assertEquals(8, cache.open("a1"))
        // The topic's messages before it left go; one after belongs to the topic registered again.
        assertEquals(listOf<Long?>(8, 1), cache.page(CacheFilter.Everything, null, 50).seqs())
    }

    @Test
    fun `pages go down from before and stop at the limit`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = (1L..6L).map { message(it) }, cursor = 6, floor = CacheFloor(CacheFilter.Everything, 0)))
        assertEquals(listOf<Long?>(6, 5), cache.page(CacheFilter.Everything, null, 2).seqs())
        assertEquals(listOf<Long?>(4, 3), cache.page(CacheFilter.Everything, 5, 2).seqs())
        assertEquals(listOf<Long?>(1), cache.page(CacheFilter.Everything, 2, 2).seqs())
    }

    @Test
    fun `a page from the floor down is empty and says where the floor is`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(8), message(7)), cursor = 8, floor = CacheFloor(CacheFilter.Everything, 7)))
        assertEquals(CachedPage(emptyList(), 7), cache.page(CacheFilter.Everything, 7, 50))
        assertEquals(CachedPage(emptyList(), 7), cache.page(CacheFilter("ta"), 7, 50))
        assertEquals(CachedPage(emptyList(), 7), cache.page(CacheFilter.Everything, 3, 50))
    }

    @Test
    fun `nothing below the floor is offered since it may have gaps`() = runTest {
        cache.open("a1")
        // A topic's page read further down than everything's: its messages fill only part of the range below the floor.
        cache.write(CacheWrite(page = listOf(message(9), message(8)), cursor = 9, floor = CacheFloor(CacheFilter.Everything, 8)))
        val onlyTa = CacheFilter("ta")
        cache.write(CacheWrite(page = listOf(message(4), message(2)), floor = CacheFloor(onlyTa, 2)))
        assertEquals(listOf<Long?>(9, 8), cache.page(CacheFilter.Everything, null, 50).seqs())
        val topicPage = cache.page(onlyTa, null, 50)
        assertEquals(listOf<Long?>(9, 8, 4, 2), topicPage.seqs())
        assertEquals(2, topicPage.floor)
    }

    @Test
    fun `a floor only goes down`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(5)), cursor = 5, floor = CacheFloor(CacheFilter.Everything, 5)))
        cache.write(CacheWrite(floor = CacheFloor(CacheFilter.Everything, 0)))
        cache.write(CacheWrite(floor = CacheFloor(CacheFilter.Everything, 4)))
        assertEquals(0, cache.page(CacheFilter.Everything, null, 50).floor)
    }

    @Test
    fun `topic and priority filters keep what matches`() = runTest {
        cache.open("a1")
        cache.write(
            CacheWrite(
                page = listOf(message(6, "tb", 5), message(5, "ta", 1), message(4, "ta", 4), message(3, "tb", 2), message(2, "ta", 5)),
                cursor = 6,
                floor = CacheFloor(CacheFilter.Everything, 0),
            ),
        )
        assertEquals(listOf<Long?>(5, 4, 2), cache.page(CacheFilter("ta"), null, 50).seqs())
        assertEquals(listOf<Long?>(6, 4, 2), cache.page(CacheFilter(minPriority = 4), null, 50).seqs())
        assertEquals(listOf<Long?>(2), cache.page(CacheFilter("ta", 4), 4, 50).seqs())
        assertEquals(listOf<Long?>(6, 4), cache.page(CacheFilter(minPriority = 4), null, 2).seqs())
    }

    @Test
    fun `messages are found by id`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(1), message(2)), cursor = 2))
        assertEquals(listOf("m1", "m2"), cache.get(listOf("m2", "gone", "m1")).map { it.message.id }.sorted())
    }

    @Test
    fun `read state stays on the phone and counts what is left unread`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(1), message(2), message(3)), cursor = 3, floor = CacheFloor(CacheFilter.Everything, 0)))
        cache.markRead(listOf("m1", "m3"))
        assertEquals(1, cache.unreadCount())
        assertEquals(listOf(false, true), cache.page(CacheFilter.Everything, 3, 50).messages.map { it.read })
        // A message written again (a page read twice) keeps its read state.
        cache.write(CacheWrite(page = listOf(message(1))))
        assertEquals(true, cache.get(listOf("m1")).single().read)
    }

    @Test
    fun `clearing drops the messages and the cursor but keeps the account`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(1)), cursor = 1, floor = CacheFloor(CacheFilter.Everything, 0)))
        cache.clear()
        assertEquals(CachedPage(emptyList(), null), cache.page(CacheFilter.Everything, null, 50))
        assertNull(cache.open("a1"))
    }

    @Test
    fun `destroying leaves nothing for the next opening`() = runTest {
        cache.open("a1")
        cache.write(CacheWrite(page = listOf(message(1)), cursor = 1, floor = CacheFloor(CacheFilter.Everything, 0)))
        cache.destroy()
        assertNull(cache.open("a1"))
        assertEquals(emptyList(), cache.get(listOf("m1")))
    }

    @Test
    fun `a message due by the cache's clock is left out of pages lookups and the unread count`() = runTest {
        cache.open("a1")
        val due = SENT_MS + HOUR_MS
        cache.write(CacheWrite(page = listOf(message(3), message(2, expiresAtMs = due), message(1, expiresAtMs = due + HOUR_MS)), cursor = 3))
        cache.write(CacheWrite(floor = CacheFloor(CacheFilter.Everything, 0)))
        assertEquals(listOf<Long?>(3, 2, 1), cache.page(CacheFilter.Everything, null, 50).seqs())
        assertEquals(3, cache.unreadCount())

        now = due
        assertEquals(listOf<Long?>(3, 1), cache.page(CacheFilter.Everything, null, 50).seqs())
        // Left out before the limit, so a page is still whole.
        assertEquals(listOf<Long?>(3, 1), cache.page(CacheFilter.Everything, null, 2).seqs())
        assertEquals(listOf("m1"), cache.get(listOf("m1", "m2")).map { it.message.id })
        assertEquals(2, cache.unreadCount())
        // Hidden, not deleted: a clock put forward by mistake destroys nothing.
        assertEquals(listOf("m2"), stored(made.second, listOf("m2")).map { it.message.id })
    }

    @Test
    fun `expiring deletes only what has been due for a day and says when the next falls due`() = runTest {
        cache.open("a1")
        val due = SENT_MS + HOUR_MS
        cache.write(CacheWrite(page = listOf(message(3), message(2, expiresAtMs = due + 2 * HOUR_MS), message(1, expiresAtMs = due)), cursor = 3))
        assertEquals(Expiry(emptySet(), due), cache.expire())

        now = due + EXPIRY_GRACE_MS - 1
        assertEquals(Expiry(setOf("m1", "m2"), null), cache.expire())
        assertEquals(listOf("m1", "m2"), stored(made.second, listOf("m1", "m2")).map { it.message.id }.sorted())

        now = due + EXPIRY_GRACE_MS
        // Connected, nothing is deleted: the server's removal is on its way.
        assertEquals(Expiry(setOf("m1", "m2"), null), cache.expire(delete = false))
        assertEquals(listOf("m1", "m2"), stored(made.second, listOf("m1", "m2")).map { it.message.id }.sorted())
        assertEquals(Expiry(setOf("m1", "m2"), null), cache.expire())
        assertEquals(listOf("m2", "m3"), stored(made.second, listOf("m1", "m2", "m3")).map { it.message.id }.sorted())
    }

    @Test
    fun `the clock offset is kept with the account and goes with it`() = runTest {
        cache.open("a1")
        assertNull(cache.clockOffset())
        cache.write(CacheWrite(cursor = 1, clockOffsetMs = -5_000))
        cache.write(CacheWrite(cursor = 2))
        assertEquals(-5_000, cache.clockOffset())
        cache.open("a2")
        assertNull(cache.clockOffset())
    }
}
