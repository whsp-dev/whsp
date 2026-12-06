package dev.whsp.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.whsp.cache.CacheDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The phone's own cache, made by a released version, carried to this one by the driver's migrations. */
class CacheMigrationTest {
    @Test
    fun `a version 1 cache keeps its messages and read flags and they never expire here`() = runTest {
        val copy = File.createTempFile("whsp-cache-v1", ".db")
        try {
            File("src/commonMain/sqldelight/databases/1.db").copyTo(copy, overwrite = true)
            val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}")
            try {
                driver.execute(null, "INSERT INTO cache_state (only_row, account_id, cursor) VALUES (1, 'a1', 7)", 0)
                driver.execute(
                    null,
                    "INSERT INTO cached_message (id, topic_id, version, ciphertext, created_at_ms, priority, seq, read) " +
                        "VALUES ('m7', 'ta', 1, 'sealed-7', ${SENT_MS + 7}, 3, 7, 1)",
                    0,
                )
                driver.execute(null, "INSERT INTO cache_floor (filter_key, seq) VALUES (':1', 0)", 0)
                CacheDb.Schema.migrate(driver, 1, CacheDb.Schema.version)

                // Long after anything sent then would have expired: the server, not the phone, removes it.
                val cache = SqlMessageCache(driver, Dispatchers.Unconfined) { SENT_MS + 30 * EXPIRY_GRACE_MS }
                assertEquals(7, cache.open("a1"))
                assertNull(cache.clockOffset())
                val kept = cache.page(CacheFilter.Everything, null, 50).messages.single()
                assertEquals(CachedMessage(message(7), read = true), kept)
                assertEquals(Expiry(emptySet(), null), cache.expire())
                cache.write(CacheWrite(page = listOf(message(8, expiresAtMs = SENT_MS)), clockOffsetMs = 1_000))
                assertEquals(1_000, cache.clockOffset())
                assertEquals(listOf("m7"), cache.page(CacheFilter.Everything, null, 50).messages.map { it.message.id })
            } finally {
                driver.close()
            }
        } finally {
            copy.delete()
        }
    }
}
