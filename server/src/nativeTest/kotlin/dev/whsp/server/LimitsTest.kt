package dev.whsp.server

import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The caps every account on a server has (docs/PROTOCOL.md §3, `GET /v1/config`; §6, `WHSP_MAX_TOPICS` and the rest). */
class LimitsTest {
    private val whspDev = ServerConfig(maxTopics = 5, maxDevices = 3, dailyMessages = 250, maxTtlSeconds = 86_400)

    @Test
    fun `config reports the caps every account has`() {
        withServer(whspDev) { _, client ->
            val config = client.get("/v1/config").body<ServerPublicConfig>()
            assertEquals(listOf(5, 3, 250, 86_400), listOf(config.maxTopicCount, config.maxDeviceCount, config.maxDailyMessageCount, config.maxTtlSeconds))
        }
        withServer { _, client ->
            val config = client.get("/v1/config").body<ServerPublicConfig>()
            assertEquals(listOf(100, 20, null, 604_800), listOf(config.maxTopicCount, config.maxDeviceCount, config.maxDailyMessageCount, config.maxTtlSeconds))
        }
    }

    @Test
    fun `a server with no device cap says null and takes any number of devices`() = withServer(ServerConfig(maxDevices = null)) { _, client ->
        assertNull(client.get("/v1/config").body<ServerPublicConfig>().maxDeviceCount)
    }

    @Test
    fun `the caps are whole numbers in range or the server does not start`() {
        assertEquals(5, ServerConfig.count("WHSP_MAX_TOPICS", "5", 100))
        assertNull(ServerConfig.count("WHSP_MAX_TOPICS", null, 100))
        listOf("0", "101", "-1", "five", "5.5", "").forEach {
            assertFailsWith<IllegalArgumentException>(it) { ServerConfig.count("WHSP_MAX_TOPICS", it, 100) }
        }
        assertFailsWith<IllegalArgumentException> { ServerConfig(maxTopics = 0) }
        assertFailsWith<IllegalArgumentException> { ServerConfig(maxDevices = ServerConfig.MAX_DEVICES_CEILING + 1) }
        assertEquals(20, ServerConfig.countOrNone("WHSP_MAX_DEVICES", null, 100, 20))
        assertEquals(7, ServerConfig.countOrNone("WHSP_MAX_DEVICES", "7", 100, 20))
        assertNull(ServerConfig.countOrNone("WHSP_MAX_DEVICES", "none", 100, 20))
        assertFailsWith<IllegalArgumentException> { ServerConfig.countOrNone("WHSP_MAX_DEVICES", "0", 100, 20) }
        assertFailsWith<IllegalArgumentException> { ServerConfig(dailyMessages = 0) }
        assertFailsWith<IllegalArgumentException> { ServerConfig(maxTtlSeconds = 3_599) }
    }

    @Test
    fun `a topic past the cap is refused with the cap it reached`() = withServer(whspDev) { _, client ->
        val first = client.ownedTopic()
        repeat(4) { client.registerAnother(first.token) }
        val refused = client.put("/v1/account/topics/${WhspCrypto.generateTopicKeyPair().topicId}") { bearer(first.token) }
        refused.assertError(HttpStatusCode.Forbidden, "topic_limit")
        assertEquals(5, refused.body<RelayError>().limit)
        // One the account already holds still registers again.
        assertEquals(HttpStatusCode.NoContent, client.put("/v1/account/topics/${first.topicId}") { bearer(first.token) }.status)
    }

    @Test
    fun `an account over a cap lowered later keeps its topics and adds none`() = runTest {
        val database = WhspDatabase.inMemory()
        try {
            val generous = RelayStore(database)
            val held = List(3) { WhspCrypto.generateTopicKeyPair().topicId }
            held.forEach { generous.registerForTest(database, it) }
            val lowered = RelayStore(database, plans = Plans(free = PlanLimits(maxTopics = 2)))
            assertEquals(false, lowered.register("acct-test", held.first()).created)
            val refused = assertFailsWith<ApiException> { lowered.register("acct-test", WhspCrypto.generateTopicKeyPair().topicId) }
            assertEquals("topic_limit" to 2, refused.code to refused.limit)
            assertEquals(3L, database.q.countTopicsForAccount("acct-test").executeAsOne())
        } finally {
            database.close()
        }
    }

    @Test
    fun `an account sends its daily messages across its topics and then waits for the next utc day`() {
        // 21:00 UTC, three hours before the next day starts.
        val clock = MutableClock(1_800_000_000_000L - 1_800_000_000_000L % DAY_MS + 21 * HOUR_MS)
        withServer(ServerConfig(dailyMessages = 3), clock) { _, client ->
            val first = client.ownedTopic()
            val second = client.registerAnother(first.token)
            val other = client.ownedTopic("mallory@example.com")
            assertEquals(HttpStatusCode.Accepted, client.send(first).status)
            assertEquals(HttpStatusCode.Accepted, client.send(second).status)
            assertEquals(HttpStatusCode.Accepted, client.send(first).status)

            val refused = client.send(second)
            refused.assertError(HttpStatusCode.Forbidden, "daily_limit")
            assertEquals(3, refused.body<RelayError>().limit)
            assertEquals((3 * HOUR_MS / 1000).toString(), refused.headers[HttpHeaders.RetryAfter])
            // Nothing refused was stored, and another account has its own day.
            assertEquals(1, client.get("/v1/topics/${second.topicId}/messages").body<List<RelayMessage>>().size)
            assertEquals(HttpStatusCode.Accepted, client.send(other).status)

            clock.now += 3 * HOUR_MS
            assertEquals(HttpStatusCode.Accepted, client.send(second).status)
        }
    }

    @Test
    fun `without a daily cap an account sends as much as the rate limit allows`() = withServer { _, client ->
        val owned = client.ownedTopic()
        repeat(5) { assertEquals(HttpStatusCode.Accepted, client.send(owned).status) }
        assertNull(client.get("/v1/config").body<ServerPublicConfig>().maxDailyMessageCount)
    }

    private suspend fun HttpClient.send(owned: OwnedTopic) = post("/v1/topics/${owned.topicId}") {
        json()
        setBody(PublishEnvelope(ciphertext = "sealed"))
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 86_400_000L
    }
}
