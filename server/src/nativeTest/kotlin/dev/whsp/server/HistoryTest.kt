package dev.whsp.server

import dev.whsp.core.MessagePage
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val ACCOUNT = "acct-test"

/** A store over a fresh database with two topics registered to [ACCOUNT], run by [block] and closed after. */
private fun withHistoryStore(clock: Clock = Clock.System, block: suspend (RelayStore, String, String) -> Unit) = runTest {
    val database = WhspDatabase.inMemory()
    try {
        val store = RelayStore(database, clock = clock)
        val (first, second) = List(2) { WhspCrypto.generateTopicKeyPair().topicId }
        store.registerForTest(database, first, ACCOUNT)
        store.registerForTest(database, second, ACCOUNT)
        block(store, first, second)
    } finally {
        database.close()
    }
}

private suspend fun RelayStore.send(topicId: String, ciphertext: String, priority: Int = 3, ttlSeconds: Int = WhspProtocol.DEFAULT_TTL_SECONDS) =
    publish(topicId, PublishEnvelope(ciphertext = ciphertext, priority = priority, ttlSeconds = ttlSeconds))

/** A page as its ciphertexts and numbers, newest first, and whether more are left. */
private fun MessagePage.brief() = messages.map { "${it.ciphertext} ${it.seq}" } to more

private suspend fun HttpClient.history(token: String, query: String = "") = get("/v1/account/messages$query") { bearer(token) }

class HistoryTest {
    @Test
    fun `pages run newest first and say when older messages are left`() = withHistoryStore { store, topicId, _ ->
        for (i in 1..5) store.send(topicId, "m$i")
        val newest = store.messages(ACCOUNT, before = null, limit = 2)
        assertEquals(listOf("m5 5", "m4 4") to true, newest.brief())
        assertEquals(5L, newest.cursor)
        assertEquals(listOf("m3 3", "m2 2") to true, store.messages(ACCOUNT, before = 4, limit = 2).brief())
        assertEquals(listOf("m1 1") to false, store.messages(ACCOUNT, before = 2, limit = 2).brief())
        // Exactly the limit left is the last page.
        assertEquals(listOf("m2 2", "m1 1") to false, store.messages(ACCOUNT, before = 3, limit = 2).brief())
        assertEquals(emptyList<String>() to false, store.messages(ACCOUNT, before = 1, limit = 2).brief())
    }

    @Test
    fun `a first page and its cursor miss nothing that arrives after them`() = withHistoryStore { store, topicId, _ ->
        val sent = (1..4).map { store.send(topicId, "m$it") }
        val first = store.messages(ACCOUNT, before = null, limit = 2)
        assertEquals(listOf("m4 4", "m3 3") to true, first.brief())

        // A message arriving and one removed between pages: the next page is read below the last one's number, not by an offset,
        // and the delta from the page's cursor carries both changes.
        store.send(topicId, "m5")
        store.delete(ACCOUNT, topicId, sent[1].id)
        assertEquals(listOf("m1 1") to false, store.messages(ACCOUNT, before = first.messages.last().seq, limit = 2).brief())
        val delta = store.sync(ACCOUNT, since = first.cursor, limit = 50)
        assertEquals(
            listOf("m5" to 5L, sent[1].id to 6L),
            delta.changes.map { change ->
                when (change) {
                    is RelayMessage -> change.ciphertext to change.seq
                    is RemovedEvent -> change.id to change.seq
                    else -> error("unexpected $change")
                }
            },
        )
    }

    @Test
    fun `a page filters by topic and by priority and leaves expired messages out`() {
        val clock = MutableClock()
        withHistoryStore(clock) { store, first, second ->
            store.send(first, "low", priority = 1)
            store.send(second, "urgent", priority = 5)
            store.send(first, "high", priority = 4)
            store.send(second, "default")
            store.send(first, "brief", priority = 5, ttlSeconds = WhspProtocol.MIN_TTL_SECONDS)
            clock.now += WhspProtocol.MIN_TTL_SECONDS * 1000L

            assertEquals(listOf("high 3", "low 1") to false, store.messages(ACCOUNT, null, 10, topicId = first).brief())
            assertEquals(listOf("high 3", "urgent 2") to false, store.messages(ACCOUNT, null, 10, minPriority = 4).brief())
            assertEquals(listOf("urgent 2") to false, store.messages(ACCOUNT, null, 10, topicId = second, minPriority = 4).brief())
            assertEquals(listOf("high 3") to true, store.messages(ACCOUNT, null, 1, topicId = first).brief())
            assertEquals(listOf("high 3") to false, store.messages(ACCOUNT, null, 1, topicId = first, minPriority = 2).brief())
            // A priority out of range is clamped: 9 is urgent only, 0 is everything.
            assertEquals(listOf("urgent 2") to false, store.messages(ACCOUNT, null, 10, minPriority = 9).brief())
            assertEquals(4, store.messages(ACCOUNT, null, 10, minPriority = 0).messages.size)
        }
    }

    @Test
    fun `the limit is clamped`() = withHistoryStore { store, first, second ->
        // Over two topics, each under its cap of 200.
        for (i in 1..WhspProtocol.MAX_HISTORY_PAGE + 10) store.send(if (i % 2 == 0) first else second, "m$i")
        val most = store.messages(ACCOUNT, before = null, limit = 1_000)
        assertEquals(WhspProtocol.MAX_HISTORY_PAGE to true, most.messages.size to most.more)
        assertEquals(listOf("m210 210") to true, store.messages(ACCOUNT, before = null, limit = 0).brief())
    }

    @Test
    fun `a topic the account does not hold is refused`() = withHistoryStore { store, _, _ ->
        val strangers = WhspCrypto.generateTopicKeyPair().topicId
        val refused = assertFailsWith<ApiException> { store.messages(ACCOUNT, null, 10, topicId = strangers) }
        assertEquals(HttpStatusCode.NotFound to "unknown_topic", refused.status to refused.code)
    }

    @Test
    fun `the history route serves only the caller's account and refuses bad parameters`() = withServer { _, client ->
        val ada = client.ownedTopic("ada@example.com")
        val bob = client.ownedTopic("bob@example.com")
        val adas = client.publish(ada, "for ada")
        client.publish(bob, "for bob")

        val page = client.history(ada.token).body<MessagePage>()
        assertEquals(MessagePage(listOf(adas.copy(seq = 1)), cursor = 1, more = false), page)
        assertEquals(1, client.history(ada.token, "?topic=${ada.topicId}&min_priority=3&limit=5").body<MessagePage>().messages.size)
        client.history(ada.token, "?topic=${bob.topicId}").assertError(HttpStatusCode.NotFound, "unknown_topic")
        client.history(ada.token, "?topic=nope").assertError(HttpStatusCode.BadRequest, "bad_topic_id")
        for (query in listOf("?before=", "?before=-1", "?before=x", "?limit=many", "?min_priority=high")) {
            client.history(ada.token, query).assertError(HttpStatusCode.BadRequest, "bad_request")
        }
        client.get("/v1/account/messages").assertError(HttpStatusCode.Unauthorized, "invalid_token")
    }

    @Test
    fun `a history answer is gzipped for a client that takes it`() = withServer { _, client ->
        val owned = client.ownedTopic()
        repeat(5) { client.publish(owned, "a message long enough to add up to a kilobyte between them $it") }
        val plain = client.history(owned.token).bodyAsBytes()
        val gzipped = client.get("/v1/account/messages") {
            bearer(owned.token)
            header(HttpHeaders.AcceptEncoding, "gzip")
        }
        assertEquals("gzip" to HttpHeaders.AcceptEncoding, gzipped.headers[HttpHeaders.ContentEncoding] to gzipped.headers[HttpHeaders.Vary])
        assertContentEquals(plain, gunzip(gzipped.bodyAsBytes(), plain.size))
    }
}
