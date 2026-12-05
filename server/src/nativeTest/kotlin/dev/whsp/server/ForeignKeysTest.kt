package dev.whsp.server

import app.cash.sqldelight.db.QueryResult
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.WhspAccountCrypto
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

// The schema's REFERENCES ... ON DELETE CASCADE hold only with SQLite's foreign_keys on, which is per connection and off by default.

private fun WhspDatabase.longs(sql: String, vararg args: String): List<Long> = driver.executeQuery(
    identifier = null,
    sql = sql,
    mapper = { cursor ->
        val rows = mutableListOf<Long>()
        while (cursor.next().value) rows += cursor.getLong(0) ?: -1
        QueryResult.Value(rows)
    },
    parameters = args.size,
) { args.forEachIndexed { i, arg -> bindString(i, arg) } }.value

private fun WhspDatabase.foreignKeys(): Long = longs("PRAGMA foreign_keys").single()

/** How many rows of each table belong to [accountId], the account's own row included. */
private fun WhspDatabase.rowsOf(accountId: String): Map<String, Long> = mapOf(
    "account" to "SELECT count(*) FROM account WHERE id = ?",
    "vault" to "SELECT count(*) FROM vault WHERE account_id = ?",
    "session" to "SELECT count(*) FROM session WHERE account_id = ?",
    "topic" to "SELECT count(*) FROM topic WHERE account_id = ?",
    "message" to "SELECT count(*) FROM message WHERE topic_id IN (SELECT id FROM topic WHERE account_id = ?)",
    "device_pairing" to "SELECT count(*) FROM device_pairing WHERE account_id = ?",
).mapValues { (_, sql) -> longs(sql, accountId).single() }

class ForeignKeysTest {
    @Test
    fun `foreign keys are on for every connection in memory and on disk`() {
        val memory = WhspDatabase.inMemory()
        try {
            assertEquals(1, memory.foreignKeys())
            assertEquals(1L, memory.db.transactionWithResult { memory.foreignKeys() })
        } finally {
            memory.close()
        }
        withTempDir("whsp-fk-") { dir ->
            val disk = WhspDatabase.open(dir.toString())
            try {
                assertEquals(1, disk.foreignKeys())
                assertEquals(1L, disk.db.transactionWithResult { disk.foreignKeys() })
                // A row pointing at nothing is refused.
                assertFails { disk.q.insertSession(ByteArray(32), "no-such-account", "web", 0, 0) }
                assertFails { disk.q.insertMessage("m", "no-such-topic", 1, "c", 3, 0, 1) }
            } finally {
                disk.close()
            }
        }
    }

    @Test
    fun `deleting an account deletes everything it holds and nothing else`() = withServer { services, client ->
        val doomed = client.ownedTopic("ada@example.com")
        val kept = client.ownedTopic("grace@example.com")
        client.publish(doomed, "goes")
        client.publish(kept, "stays")
        val started = client.post("/v1/auth/device/start") {
            json()
            setBody(DevicePairStartRequest(WhspAccountCrypto.generatePairingKeyPair().publicKey))
        }.body<DevicePairStartResponse>()
        val minted = client.post("/v1/auth/device/mint-token") {
            json()
            bearer(doomed.token)
            setBody(DeviceMintTokenRequest(started.userCode))
        }
        assertEquals(HttpStatusCode.OK, minted.status)
        val database = services.database
        val doomedId = services.auth.authenticate("Bearer ${doomed.token}").accountId
        val keptId = services.auth.authenticate("Bearer ${kept.token}").accountId
        val keptRows = database.rowsOf(keptId)
        // Signed up (account, vault, session), a topic with a message, and a pairing that minted a second session.
        assertEquals(
            mapOf("account" to 1L, "vault" to 1L, "session" to 2L, "topic" to 1L, "message" to 1L, "device_pairing" to 1L),
            database.rowsOf(doomedId),
        )

        database.driver.execute(null, "DELETE FROM account WHERE id = ?", 1) { bindString(0, doomedId) }
        assertEquals(0, database.rowsOf(doomedId).values.sum())
        assertEquals(0, database.longs("SELECT count(*) FROM message WHERE topic_id = ?", doomed.topicId).single())
        assertEquals(keptRows, database.rowsOf(keptId))
        client.post("/v1/auth/logout") { bearer(doomed.token) }.assertError(HttpStatusCode.Unauthorized, "invalid_token")
    }
}
