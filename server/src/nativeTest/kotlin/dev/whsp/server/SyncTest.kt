package dev.whsp.server

import dev.whsp.core.LiveEvent
import dev.whsp.core.LivePingFrame
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.PongEvent
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncPage
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicRemovedEvent
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

private const val ACCOUNT = "acct-test"
private const val HOUR_MS = 3_600_000L

/** A store over a fresh database with one topic registered to [ACCOUNT], run by [block] and closed after. */
private fun withSyncStore(maxMessages: Int = 200, clock: Clock = Clock.System, block: suspend (RelayStore, WhspDatabase, String) -> Unit) = runTest {
    val database = WhspDatabase.inMemory()
    try {
        val store = RelayStore(database, maxMessagesPerTopic = maxMessages, clock = clock)
        val topicId = WhspCrypto.generateTopicKeyPair().topicId
        store.registerForTest(database, topicId, ACCOUNT)
        block(store, database, topicId)
    } finally {
        database.close()
    }
}

private suspend fun RelayStore.send(topicId: String, ciphertext: String, ttlSeconds: Int = WhspProtocol.DEFAULT_TTL_SECONDS) =
    publish(topicId, PublishEnvelope(ciphertext = ciphertext, ttlSeconds = ttlSeconds))

/** A change as id and number, to compare pages by. */
private fun LiveEvent.brief(): String = when (this) {
    is RelayMessage -> "message $ciphertext $seq"
    is RemovedEvent -> "removed $id $seq"
    is TopicRemovedEvent -> "topic_removed $seq"
    else -> toString()
}

private fun SyncPage.briefs() = changes.map { it.brief() }

private suspend fun HttpClient.sync(token: String, since: Long, limit: Int? = null) =
    get("/v1/account/sync?since=$since" + (limit?.let { "&limit=$it" } ?: "")) { bearer(token) }

private suspend fun DefaultClientWebSocketSession.subscribe(frame: LiveSubscribeFrame) = send(Frame.Text(whspJson.encodeToString(frame)))

class SyncTest {
    @Test
    fun `a delta carries new messages and every kind of removal in order`() {
        val clock = MutableClock()
        withSyncStore(maxMessages = 2, clock = clock) { store, _, topicId ->
            val first = store.send(topicId, "m1")
            val second = store.send(topicId, "m2")
            val start = store.sync(ACCOUNT, since = 0, limit = 50)
            assertEquals(listOf("message m1 1", "message m2 2"), start.briefs())
            assertEquals(2L, start.cursor)

            // The cap pushes m1 out, a client deletes m2, and m3 expires: each one leaves a numbered tombstone.
            val third = store.send(topicId, "m3", ttlSeconds = WhspProtocol.MIN_TTL_SECONDS)
            store.delete(ACCOUNT, topicId, second.id)
            val delta = store.sync(ACCOUNT, since = start.cursor, limit = 50)
            assertEquals(listOf("message m3 3", "removed ${first.id} 4", "removed ${second.id} 5"), delta.briefs())
            assertEquals(5L, delta.cursor)

            clock.now += HOUR_MS
            store.reap()
            val expired = store.sync(ACCOUNT, since = delta.cursor, limit = 50)
            assertEquals(listOf("removed ${third.id} 6"), expired.briefs())
            assertEquals(SyncPage(emptyList(), cursor = 6, more = false), store.sync(ACCOUNT, since = 6, limit = 50))
        }
    }

    @Test
    fun `every message says when it expires wherever it is read`() {
        val clock = MutableClock()
        withSyncStore(clock = clock) { store, _, topicId ->
            val sent = store.send(topicId, "m1", ttlSeconds = WhspProtocol.MIN_TTL_SECONDS)
            val expires = clock.now + HOUR_MS
            assertEquals(expires, sent.expiresAtMs)
            clock.now += 1_000
            assertEquals(listOf(expires), store.sync(ACCOUNT, since = 0, limit = 50).changes.map { (it as RelayMessage).expiresAtMs })
            assertEquals(listOf(expires), store.messages(ACCOUNT, before = null, limit = 50).messages.map { it.expiresAtMs })
            assertEquals(listOf(expires), store.history(topicId).map { it.expiresAtMs })
        }
    }

    @Test
    fun `a cursor older than the kept tombstones or newer than the account expires`() {
        val clock = MutableClock()
        withSyncStore(clock = clock) { store, database, topicId ->
            val message = store.send(topicId, "m1")
            store.delete(ACCOUNT, topicId, message.id)
            // A tombstone is kept for the longest ttl, and pruned only after it.
            clock.now += WhspProtocol.MAX_TTL_SECONDS * 1000L
            store.send(topicId, "m2")
            store.reap()
            assertEquals(listOf("removed ${message.id} 2", "message m2 3"), store.sync(ACCOUNT, since = 1, limit = 50).briefs())

            clock.now += 1
            store.reap()
            assertEquals(2L, database.q.syncState(ACCOUNT).executeAsOne().pruned_seq)
            for (since in listOf(0L, 1L, 4L)) {
                val refused = assertFailsWith<ApiException> { store.sync(ACCOUNT, since = since, limit = 50) }
                assertEquals(HttpStatusCode.Gone to "cursor_expired", refused.status to refused.code, "since $since")
            }
            assertEquals(listOf("message m2 3"), store.sync(ACCOUNT, since = 2, limit = 50).briefs())
        }
    }

    @Test
    fun `pages stop at the limit and what arrives between them comes in a later page`() = withSyncStore { store, _, topicId ->
        val sent = (1..5).map { store.send(topicId, "m$it") }
        val first = store.sync(ACCOUNT, since = 0, limit = 2)
        assertEquals(SyncPage(sent.take(2).mapIndexed { i, m -> m.copy(seq = i + 1L) }, cursor = 2, more = true), first)

        // Between pages: a new message, a removal of one already sent and of one not sent yet.
        store.send(topicId, "m6")
        store.delete(ACCOUNT, topicId, sent[0].id)
        store.delete(ACCOUNT, topicId, sent[3].id)
        val second = store.sync(ACCOUNT, since = first.cursor, limit = 2)
        assertEquals(listOf("message m3 3", "message m5 5") to true, second.briefs() to second.more)
        assertEquals(5L, second.cursor)
        // Exactly the limit left is the last page.
        val last = store.sync(ACCOUNT, since = second.cursor, limit = 3)
        assertEquals(listOf("message m6 6", "removed ${sent[0].id} 7", "removed ${sent[3].id} 8"), last.briefs())
        assertEquals(8L to false, last.cursor to last.more)

        // Applied in order, the pages leave what the store holds.
        val held = mutableMapOf<String, String>()
        (first.changes + second.changes + last.changes).forEach { change ->
            when (change) {
                is RelayMessage -> held[change.id] = change.ciphertext
                is RemovedEvent -> held.remove(change.id)
                else -> error("unexpected $change")
            }
        }
        assertEquals(store.history(topicId).associate { it.id to it.ciphertext }, held)
    }

    @Test
    fun `a topic removed from the account is one change and a topic added brings its messages`() = withSyncStore { store, database, topicId ->
        store.send(topicId, "kept until the topic goes")
        val cursor = store.sync(ACCOUNT, since = 0, limit = 50).cursor

        val added = WhspCrypto.generateTopicKeyPair().topicId
        store.registerForTest(database, added, ACCOUNT)
        store.send(added, "in the new topic")
        store.unregister(ACCOUNT, topicId)
        // The same id registered again is a new topic: its messages come after its removal.
        store.registerForTest(database, topicId, ACCOUNT)
        store.send(topicId, "in the topic again")
        val delta = store.sync(ACCOUNT, since = cursor, limit = 50)
        assertEquals(listOf("message in the new topic 2", "topic_removed 3", "message in the topic again 4"), delta.briefs())
        assertEquals(listOf(added, topicId, topicId), delta.changes.map { (it as? RelayMessage)?.topicId ?: (it as TopicRemovedEvent).topicId })
    }

    @Test
    fun `the sync route serves only the caller's account and refuses bad cursors`() = withServer { _, client ->
        val ada = client.ownedTopic("ada@example.com")
        val bob = client.ownedTopic("bob@example.com")
        client.publish(ada, "for ada")
        client.publish(bob, "for bob 1")
        client.publish(bob, "for bob 2")

        val adas = client.sync(ada.token, since = 0).body<SyncPage>()
        assertEquals(listOf(ada.topicId to 1L), adas.changes.map { (it as RelayMessage).topicId to it.seq })
        val bobs = client.sync(bob.token, since = 0, limit = 1).body<SyncPage>()
        assertEquals(listOf(bob.topicId to 1L), bobs.changes.map { (it as RelayMessage).topicId to it.seq })
        assertEquals(1L to true, bobs.cursor to bobs.more)
        // Ada deleting Bob's message is refused and leaves Bob's changes alone.
        val bobsMessage = bobs.changes.single() as RelayMessage
        client.delete("/v1/topics/${bob.topicId}/messages/${bobsMessage.id}") { bearer(ada.token) }
            .assertError(HttpStatusCode.NotFound, "unknown_topic")
        assertEquals(2L, client.sync(bob.token, since = 1).body<SyncPage>().cursor)

        client.get("/v1/account/sync?since=0").assertError(HttpStatusCode.Unauthorized, "invalid_token")
        for (query in listOf("", "?since=", "?since=abc", "?since=-1", "?since=0&limit=many")) {
            client.get("/v1/account/sync$query") { bearer(ada.token) }.assertError(HttpStatusCode.BadRequest, "bad_request")
        }
        client.sync(ada.token, since = 2).assertError(HttpStatusCode.Gone, "cursor_expired")
    }

    @Test
    fun `the account socket replays a delta then streams numbered events with no gap and no repeat`() = withLiveServer { services, client, ws ->
        val owned = client.ownedTopic()
        val accountId = services.database.q.topicOwner(owned.topicId).executeAsOne()
        // More than one replay page, so the replay is read a page at a time; over two topics, each under its cap.
        val other = client.registerAnother(owned.token)
        val stored = (1..WhspProtocol.DEFAULT_SYNC_PAGE + 20).map {
            services.relay.send(if (it % 2 == 0) owned.topicId else other.topicId, "m$it")
        }
        services.relay.delete(accountId, other.topicId, stored[0].id)
        val removedSeq = stored.size + 1L

        client.webSocket("$ws/v1/account/ws") {
            subscribe(LiveSubscribeFrame(token = owned.token, since = 1))
            // Published while the replay may still be going: it comes once, in the replay or after it.
            val during = services.relay.send(owned.topicId, "during")
            val seen = mutableListOf<LiveEvent>()
            while (seen.none { it is SyncedEvent }) seen += nextEvent()
            val synced = assertIs<SyncedEvent>(seen.last())
            if (checkNotNull(synced.seq) < removedSeq + 1) seen += nextEvent()

            val numbered = seen.filterNot { it is SyncedEvent }
            val seqs = numbered.map { (it as? RelayMessage)?.seq ?: checkNotNull((it as RemovedEvent).seq) }
            assertEquals((2..removedSeq + 1).toList(), seqs)
            assertEquals("removed ${stored[0].id} $removedSeq", numbered[numbered.size - 2].brief())
            assertEquals(during.copy(seq = removedSeq + 1), numbered.last())

            // Live from here, every event numbered; a topic added later is followed too, and a topic removed is one event.
            val added = client.registerAnother(owned.token)
            val later = client.publish(added, "later")
            assertEquals(later.copy(seq = removedSeq + 2), nextEvent())
            client.delete("/v1/account/topics/${owned.topicId}") { bearer(owned.token) }
            assertEquals(TopicRemovedEvent(owned.topicId, removedSeq + 3), nextEvent())
        }
    }

    @Test
    fun `following the account replaces the topics a connection followed`() = withLiveServer { _, client, ws ->
        val owned = client.ownedTopic()
        val stored = client.publish(owned, "stored")
        client.webSocket("$ws/v1/account/ws") {
            subscribe(LiveSubscribeFrame(token = owned.token, topicIds = listOf(owned.topicId)))
            assertEquals(listOf(stored, SyncedEvent(owned.topicId)), List(2) { nextEvent() })
            subscribe(LiveSubscribeFrame(token = owned.token, since = 1))
            assertEquals(SyncedEvent(seq = 1), nextEvent())
            val live = client.publish(owned, "live")
            send(Frame.Text(whspJson.encodeToString(LivePingFrame())))
            // Once, numbered: the topic subscription made before no longer sends it.
            assertEquals(listOf(live.copy(seq = 2), PongEvent), List(2) { nextEvent() })

            // Naming topics again on a connection that follows its account would send their events twice.
            subscribe(LiveSubscribeFrame(token = owned.token, topicIds = listOf(owned.topicId)))
            val reason = withTimeout(WAIT_MS) { closeReason.await() }
            assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "bad_request"), reason)
        }
    }

    @Test
    fun `the account socket closes on a cursor it cannot serve`() = withLiveServer { _, client, ws ->
        val owned = client.ownedTopic()
        for ((since, code) in listOf(5L to "cursor_expired", -1L to "bad_request")) {
            client.webSocket("$ws/v1/account/ws") {
                subscribe(LiveSubscribeFrame(token = owned.token, since = since))
                val reason = withTimeout(WAIT_MS) { closeReason.await() }
                assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, code), reason, "since $since")
            }
        }
    }
}
