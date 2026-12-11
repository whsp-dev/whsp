package dev.whsp.server

import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import dev.whsp.server.db.WhspDb
import dev.whsp.server.db.WhspDbQueries
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals

// The upgrade a server makes when a new release opens the database an older one left: SQLDelight runs each numbered migration
// (server/src/commonMain/sqldelight/migrations/<n>.sqm takes version n to n + 1) from the file's user_version up to the current one.
// Version 1 is the first release's schema, kept as databases/1.db (the build verifies the migrations against it too); its data is
// written here as a version 1 server would have. A migration that changes a table adds rows to V1_DATA, or a later version's file
// and data, as its change needs.

/** A schema that only states [version]: opening a file without one stamps it, creating nothing. */
private class VersionOnly(override val version: Long) : SqlSchema<QueryResult.Value<Unit>> {
    override fun create(driver: SqlDriver) = QueryResult.Unit

    override fun migrate(driver: SqlDriver, oldVersion: Long, newVersion: Long, vararg callbacks: AfterVersion) = QueryResult.Unit
}

/** One of everything, in version 1's columns. */
private val V1_DATA = listOf(
    "INSERT INTO account VALUES ('acct-1', 'ada@example.com', X'00', X'01', X'02', X'03', 1000)",
    "INSERT INTO vault VALUES ('acct-1', 3, 'vault', 'pw-wrapped', 'rec-wrapped', 2000)",
    "INSERT INTO session VALUES (X'0A0B', 'acct-1', 'web', 1000, 3000)",
    "INSERT INTO account VALUES ('acct-2', 'bob@example.com', X'00', X'01', X'02', X'03', 1000)",
    "INSERT INTO topic VALUES ('topic-1', 'acct-1', 1500)",
    "INSERT INTO topic VALUES ('topic-2', 'acct-2', 1500)",
    "INSERT INTO message(id, topic_id, version, ciphertext, priority, created_at_ms, expires_at_ms) " +
        "VALUES ('msg-1', 'topic-1', 1, 'sealed', 4, 2500, 9000000000000)",
    "INSERT INTO message(id, topic_id, version, ciphertext, priority, created_at_ms, expires_at_ms) " +
        "VALUES ('msg-2', 'topic-2', 1, 'sealed-2', 3, 2600, 9000000000000)",
    "INSERT INTO message(id, topic_id, version, ciphertext, priority, created_at_ms, expires_at_ms) " +
        "VALUES ('msg-3', 'topic-1', 1, 'sealed-3', 3, 2700, 9000000000000)",
    "INSERT INTO device_pairing VALUES ('pair-1', 'ABCD-EFGH', 'whsp_pair_pub_x', 'laptop', 'approving', 'acct-1', X'0C', NULL, 1000, " +
        "9000000000000)",
)

/** 9: a topic from before is sealed, with no key or token; a webhook topic is found by its token's hash. */
private fun checkWebhookTopics(q: WhspDbQueries) {
    val before = q.topicById("topic-1").executeAsOne()
    assertEquals(Triple("acct-1", "sealed", null), Triple(before.account_id, before.kind, before.public_key))
    q.insertTopic("topic-3", "acct-2", 7000, "webhook", "whsp_pub_x", byteArrayOf(0x0D))
    assertEquals("topic-3", q.topicByWebhookToken(byteArrayOf(0x0D)).executeAsOne().id)
    assertEquals(null, q.topicByWebhookToken(byteArrayOf(0x0E)).executeAsOneOrNull())
}

/** 10: an account from before is on the free plan and never paid; a subscription and a payment outlive their account, marked. */
private fun checkPlans(q: WhspDbQueries) {
    assertEquals(emptyList(), q.planSubscriptions("acct-1").executeAsList())
    q.insertSubscription("sub_1", "acct-1", "cus_1", "active", 0, null, 8_000)
    q.insertPayment("in_1", "acct-1", "invoice", "cus_1", "sub_1", null, "month", 300, "eur", 8_000, 9_000, 0)
    assertEquals(9_000L, q.planSubscriptions("acct-1").executeAsOne().paid_until_ms)
    q.insertInvoiceIntent("pi_1", "in_1")
    assertEquals("in_1", q.invoiceForIntent("pi_1").executeAsOne())
    q.countPublishHour("acct-1", 500)
    q.countPublishHour("acct-1", 500)
    assertEquals(2L, q.publishedByAccountSince("acct-1", 500).executeAsOne())
    q.markPaymentsAccountDeleted("acct-1")
    q.markSubscriptionsAccountDeleted("acct-1")
    q.deleteAccount("acct-1")
    val payment = q.paymentById("in_1").executeAsOne()
    assertEquals(null to 1L, payment.account_id to payment.account_deleted, "a payment outlives its account")
    assertEquals("sub_1", q.liveDeletedSubscriptions().executeAsOne().id)
    assertEquals(0L, q.publishedByAccountSince("acct-1", 0).executeAsOne())
}

/** 10 (to version 11): a pairing from before keeps everything but the device name, which is gone, as it is from sessions. */
private fun checkNoDeviceNames(upgraded: WhspDatabase) {
    val pairing = upgraded.q.livePairingByCode("ABCD-EFGH", 0).executeAsOne()
    assertEquals(Triple("whsp_pair_pub_x", "approving", "acct-1"), Triple(pairing.cli_public_key, pairing.status, pairing.account_id))
    for (table in listOf("device_pairing", "session")) {
        assertEquals(listOf(listOf("0")), upgraded.query("SELECT count(*) FROM pragma_table_info('$table') WHERE name = 'device_name'"))
    }
}

/** 9 onwards, each in its own check. */
private fun checkLaterVersions(q: WhspDbQueries) {
    checkWebhookTopics(q)
    checkPlans(q)
}

class MigrationTest {
    @Test
    fun `a version 1 database opens migrated to the current schema with its data`() = withTempDir("whsp-migrate-") { dir ->
        val released = Path(projectRoot, "server/src/commonMain/sqldelight/databases/1.db")
        SystemFileSystem.source(released).buffered().use { from ->
            SystemFileSystem.sink(Path(dir, "whsp.db")).buffered().use { it.transferFrom(from) }
        }
        val old = NativeSqliteDriver(
            schema = VersionOnly(1),
            name = "whsp.db",
            onConfiguration = { it.copy(extendedConfig = it.extendedConfig.copy(basePath = dir.toString())) },
        )
        try {
            V1_DATA.forEach { old.execute(null, it, 0) }
        } finally {
            old.close()
        }

        val fresh = WhspDatabase.inMemory()
        val upgraded = WhspDatabase.open(dir.toString())
        try {
            assertEquals(WhspDb.Schema.version.toString(), upgraded.query("PRAGMA user_version").single().single())
            assertEquals(fresh.schema(), upgraded.schema())
            val q = upgraded.q
            assertEquals("ada@example.com", q.accountById("acct-1").executeAsOne().email)
            assertEquals(3, q.vaultByAccount("acct-1").executeAsOne().revision)
            assertEquals("acct-1", q.sessionByHash(byteArrayOf(0x0A, 0x0B)).executeAsOne().account_id)
            assertEquals("acct-1", q.topicOwner("topic-1").executeAsOne())
            assertEquals(listOf("sealed", "sealed-3"), q.messagesAfter("topic-1", 0, 0).executeAsList().map { it.ciphertext })
            // 2: each stored message is numbered in its account, in the order it arrived, and each account goes on from its highest.
            val synced = q.syncMessages("acct-1", 0, Long.MAX_VALUE, 0, 10).executeAsList()
            assertEquals(listOf("msg-1" to 1L, "msg-3" to 3L), synced.map { it.id to it.account_seq })
            assertEquals(3, q.syncState("acct-1").executeAsOne().sync_seq)
            assertEquals(listOf("msg-2"), q.syncMessages("acct-2", 0, Long.MAX_VALUE, 0, 10).executeAsList().map { it.id })
            assertEquals(0, q.syncState("acct-2").executeAsOne().pruned_seq)
            // 3: one topic's history, newest first.
            assertEquals(listOf("msg-3", "msg-1"), q.topicHistoryPage("topic-1", Long.MAX_VALUE, 1, 0, 10).executeAsList().map { it.id })
            checkNoDeviceNames(upgraded)
            // 4: a device belongs to an existing session, its mutes to the device, and both go with the session.
            q.insertDevice("acct-1", "device-1", byteArrayOf(0x0A, 0x0B), "android", "push-1", 4000, 4000, null, null, null, null)
            q.insertMutedTopic("acct-1", "device-1", "topic-1")
            assertEquals(listOf("push-1" to setOf("topic-1")), DeviceStore(upgraded).targets("acct-1").map { it.pushToken to it.mutedTopicIds })
            q.deleteSession(byteArrayOf(0x0A, 0x0B))
            assertEquals(emptyList(), DeviceStore(upgraded).targets("acct-1"))
            assertEquals(listOf(listOf("0")), upgraded.query("SELECT count(*) FROM device_muted_topic"))
            // 5: a browser keeps its subscription's keys, and the server makes its web push key once and keeps it.
            q.insertSession(byteArrayOf(0x0C), "acct-1", 5000, 5000)
            q.insertDevice("acct-1", "device-2", byteArrayOf(0x0C), "web", "https://fcm.googleapis.com/fcm/send/x", 5000, 5000, "key", "auth", null, null)
            assertEquals("auth", DeviceStore(upgraded).targets("acct-1").single().pushKeys?.auth)
            val vapid = VapidKey.load(upgraded)
            assertEquals(vapid.publicKeyBase64, VapidKey.load(upgraded).publicKeyBase64)
            // 6: an account that sent nothing yet has a count of none, from no day, and keeps the one it's given.
            val count = q.publishCount("acct-1").executeAsOne()
            assertEquals(0L to 0L, count.publish_day to count.publish_count)
            q.setPublishCount(20_500, 7, "acct-1")
            assertEquals(20_500L to 7L, q.publishCount("acct-1").executeAsOne().let { it.publish_day to it.publish_count })
            assertEquals(0L, q.publishCount("acct-2").executeAsOne().publish_count)
            // 7: an iPhone keeps which of Apple's services its token belongs to, and a device from before has none.
            q.insertDevice("acct-1", "device-3", byteArrayOf(0x0C), "ios", "0a".repeat(32), 6000, 6000, "key", "auth", "development", "c2VhbGVk")
            val environments = DeviceStore(upgraded).targets("acct-1").associate { it.deviceId to it.apnsEnvironment }
            assertEquals(mapOf("device-2" to null, "device-3" to "development"), environments)
            // 8: a device keeps its name only sealed, and one from before has none.
            val names = DeviceStore(upgraded).list("acct-1").devices.associate { it.id to it.sealedName }
            assertEquals(mapOf("device-2" to null, "device-3" to "c2VhbGVk"), names)
            checkLaterVersions(q)
        } finally {
            upgraded.close()
            fresh.close()
        }
    }
}
