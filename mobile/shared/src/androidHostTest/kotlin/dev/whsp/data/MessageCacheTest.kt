package dev.whsp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.whsp.cache.CacheDb
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

fun message(seq: Long, topic: String = "ta", priority: Int = 3) = RelayMessage("m$seq", topic, 1, "sealed-$seq", 1_800_000_000_000 + seq, priority, seq)

/** A cache in a database of its own in memory, gone when the driver closes. */
fun memoryCache(): Pair<SqlMessageCache, JdbcSqliteDriver> {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    CacheDb.Schema.create(driver)
    return SqlMessageCache(driver, Dispatchers.Unconfined) to driver
}

/** What every cache does (web/src/lib/app/cacheContract.ts), on the app's SQLite cache. */
class MessageCacheTest {
    private val made = memoryCache()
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
}
