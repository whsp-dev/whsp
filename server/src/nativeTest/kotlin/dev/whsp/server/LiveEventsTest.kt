package dev.whsp.server

import dev.whsp.core.LiveEvent
import dev.whsp.core.LivePingFrame
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PongEvent
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicErrorEvent
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The deliveries waiting in [this], without waiting for more. */
private fun ReceiveChannel<Delivery>.drain(): List<Delivery> = generateSequence { tryReceive().getOrNull() }.toList()

private fun List<Delivery>.events(): List<LiveEvent> = filterIsInstance<Delivery.Event>().map { it.event }

/** A store over [database] with one topic registered, and that topic's keys. */
private suspend fun storeWithTopic(database: WhspDatabase, clock: Clock = Clock.System, maxMessages: Int = 200) =
    RelayStore(database, maxMessagesPerTopic = maxMessages, clock = clock).let { store ->
        val keys = WhspCrypto.generateTopicKeyPair()
        store.registerForTest(database, keys.topicId)
        store to keys.topicId
    }

private suspend fun withStore(block: suspend (WhspDatabase) -> Unit) {
    val database = WhspDatabase.inMemory()
    try {
        block(database)
    } finally {
        database.close()
    }
}

class LiveEventsTest {
    @Test
    fun `a subscriber gets its replay and then each message and removal in order`() = runTest {
        withStore { database ->
            val (store, topicId) = storeWithTopic(database)
            val stored = store.publish(topicId, PublishEnvelope(ciphertext = "c1"))
            val sink = Sink()
            store.subscribe(topicId, sink)
            val live = store.publish(topicId, PublishEnvelope(ciphertext = "c2"))
            assertTrue(store.delete("acct-test", topicId, stored.id))

            val deliveries = sink.deliveries.drain()
            val replay = assertIs<Delivery.Replay>(deliveries.first())
            assertEquals(listOf(stored), replay.messages)
            assertEquals(listOf(live, RemovedEvent(stored.id, topicId)), deliveries.drop(1).events())
        }
    }

    @Test
    fun `a message pushed out by the topic cap is a removal event`() = runTest {
        withStore { database ->
            val (store, topicId) = storeWithTopic(database, maxMessages = 2)
            val oldest = store.publish(topicId, PublishEnvelope(ciphertext = "c1"))
            store.publish(topicId, PublishEnvelope(ciphertext = "c2"))
            val sink = Sink()
            store.subscribe(topicId, sink)
            val newest = store.publish(topicId, PublishEnvelope(ciphertext = "c3"))

            assertEquals(listOf(newest, RemovedEvent(oldest.id, topicId)), sink.deliveries.drain().drop(1).events())
            assertEquals(listOf("c2", "c3"), store.history(topicId).map { it.ciphertext })
        }
    }

    @Test
    fun `an expired message is swept and its removal sent`() = runTest {
        withStore { database ->
            val clock = MutableClock()
            val (store, topicId) = storeWithTopic(database, clock)
            val short = store.publish(topicId, PublishEnvelope(ciphertext = "short", ttlSeconds = WhspProtocol.MIN_TTL_SECONDS))
            store.publish(topicId, PublishEnvelope(ciphertext = "long"))
            val sink = Sink()
            store.subscribe(topicId, sink)
            sink.deliveries.drain()

            clock.now += WhspProtocol.MIN_TTL_SECONDS * 1000L - 1
            store.reap()
            assertEquals(emptyList(), sink.deliveries.drain())
            clock.now += 1
            store.reap()
            assertEquals(listOf<LiveEvent>(RemovedEvent(short.id, topicId)), sink.deliveries.drain().events())
            assertEquals(listOf("long"), store.history(topicId).map { it.ciphertext })
        }
    }

    @Test
    fun `unregistering a topic tells its subscribers it is gone`() = runTest {
        withStore { database ->
            val (store, topicId) = storeWithTopic(database)
            val sink = Sink()
            store.subscribe(topicId, sink)
            store.unregister("acct-test", topicId)
            val gone = assertIs<Delivery.TopicGone>(sink.deliveries.drain().last())
            assertEquals(topicId, gone.topicId)
        }
    }

    @Test
    fun `a connection too slow to keep up is cut off`() = runTest {
        withStore { database ->
            val (store, topicId) = storeWithTopic(database)
            val sink = Sink(capacity = 2)
            store.subscribe(topicId, sink)
            repeat(3) { store.publish(topicId, PublishEnvelope(ciphertext = "c$it")) }
            assertEquals(2, sink.deliveries.drain().size)
            assertTrue(sink.deliveries.tryReceive().isClosed)
        }
    }

    @Test
    fun `an unsubscribed sink hears nothing more`() = runTest {
        withStore { database ->
            val (store, topicId) = storeWithTopic(database)
            val sink = Sink()
            store.subscribe(topicId, sink)
            store.unsubscribe(sink)
            sink.deliveries.drain()
            store.publish(topicId, PublishEnvelope(ciphertext = "c1"))
            assertNull(sink.deliveries.tryReceive().getOrNull())
        }
    }

    @Test
    fun `the topic socket sends typed frames for stored live and removed messages`() = withLiveServer { _, client, ws ->
        val owned = client.ownedTopic()
        val stored = client.publish(owned, "stored")
        client.webSocket("$ws/v1/topics/${owned.topicId}/ws") {
            assertEquals(stored, nextEvent())
            assertEquals(SyncedEvent(owned.topicId), nextEvent())
            val live = client.publish(owned, "live")
            assertEquals(live, nextEvent())
            client.delete("/v1/topics/${owned.topicId}/messages/${stored.id}") { bearer(owned.token) }
            assertEquals(RemovedEvent(stored.id, owned.topicId), nextEvent())

            // Unregistered, the topic is gone: the socket closes with the code a refused topic gets.
            client.delete("/v1/account/topics/${owned.topicId}") { bearer(owned.token) }
            val reason = withTimeout(WAIT_MS) { closeReason.await() }
            assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unknown_topic"), reason)
        }
    }

    @Test
    fun `one account socket follows several topics and refuses another account's`() = withLiveServer { _, client, ws ->
        val first = client.ownedTopic("ada@example.com")
        val second = client.registerAnother(first.token)
        val stranger = client.ownedTopic("mallory@example.com")
        val stored = client.publish(second, "stored")
        client.webSocket("$ws/v1/account/ws") {
            val frame = LiveSubscribeFrame(token = first.token, topicIds = listOf(first.topicId, second.topicId, stranger.topicId, "nope"))
            send(Frame.Text(whspJson.encodeToString(frame)))
            assertEquals(SyncedEvent(first.topicId), nextEvent())
            assertEquals(stored, nextEvent())
            assertEquals(SyncedEvent(second.topicId), nextEvent())
            assertEquals("unknown_topic", assertIs<TopicErrorEvent>(nextEvent()).error)
            assertEquals("bad_topic_id", assertIs<TopicErrorEvent>(nextEvent()).error)

            val live = client.publish(first, "live")
            assertEquals(live, nextEvent())
            client.delete("/v1/topics/${second.topicId}/messages/${stored.id}") { bearer(first.token) }
            assertEquals(RemovedEvent(stored.id, second.topicId), nextEvent())

            // Subscribing again reloads the topic: what it holds now, then synced.
            send(Frame.Text(whspJson.encodeToString(frame.copy(topicIds = listOf(first.topicId)))))
            assertEquals(live, nextEvent())
            assertEquals(SyncedEvent(first.topicId), nextEvent())

            // Unregistering one topic is an error event for it; the connection carries on with the rest.
            client.delete("/v1/account/topics/${second.topicId}") { bearer(first.token) }
            val gone = assertIs<TopicErrorEvent>(nextEvent())
            assertEquals(second.topicId to "unknown_topic", gone.topicId to gone.error)
            assertEquals(client.publish(first, "still live"), nextEvent())
        }
    }

    @Test
    fun `the account socket answers each ping with a pong after what it already had waiting`() = withLiveServer { _, client, ws ->
        val owned = client.ownedTopic()
        val stored = client.publish(owned, "stored")
        val ping = Frame.Text(whspJson.encodeToString(LivePingFrame()))
        client.webSocket("$ws/v1/account/ws") {
            // Before subscribing too: a ping needs no token.
            send(ping)
            val pong = withTimeout(WAIT_MS) { incoming.receive() }
            assertEquals("""{"type":"pong"}""", assertIs<Frame.Text>(pong).readText())

            send(Frame.Text(whspJson.encodeToString(LiveSubscribeFrame(token = owned.token, topicIds = listOf(owned.topicId)))))
            send(ping)
            assertEquals(listOf(stored, SyncedEvent(owned.topicId), PongEvent), List(3) { nextEvent() })
            assertEquals(client.publish(owned, "live"), nextEvent())
        }
    }

    @Test
    fun `the account socket closes on a bad token or a frame that is not a subscribe`() = withLiveServer { _, client, ws ->
        val owned = client.ownedTopic()
        val frames = mapOf(
            whspJson.encodeToString(LiveSubscribeFrame(token = "whsp_tok_nope", topicIds = listOf(owned.topicId))) to "invalid_token",
            """{"type":"publish","token":"${owned.token}","topic_ids":[]}""" to "bad_request",
            "not json" to "bad_request",
            whspJson.encodeToString(LiveSubscribeFrame(token = owned.token, topicIds = List(101) { "t$it" })) to "bad_request",
        )
        for ((text, code) in frames) {
            client.webSocket("$ws/v1/account/ws") {
                send(Frame.Text(text))
                val reason = withTimeout(WAIT_MS) { closeReason.await() }
                assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, code), reason, text)
            }
        }
    }

    @Test
    fun `a ttl under an hour is refused and a longer one is kept for the longest`() = withServer { _, client ->
        val owned = client.ownedTopic()
        suspend fun publish(ttl: Int) = client.post("/v1/topics/${owned.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = "c", ttlSeconds = ttl))
        }
        listOf(0, 60, WhspProtocol.MIN_TTL_SECONDS - 1).forEach { publish(it).assertError(HttpStatusCode.BadRequest, "bad_ttl") }
        val kept = mapOf(
            WhspProtocol.MIN_TTL_SECONDS to WhspProtocol.MIN_TTL_SECONDS,
            WhspProtocol.DEFAULT_TTL_SECONDS to WhspProtocol.DEFAULT_TTL_SECONDS,
            WhspProtocol.MAX_TTL_SECONDS to WhspProtocol.MAX_TTL_SECONDS,
            WhspProtocol.MAX_TTL_SECONDS + 1 to WhspProtocol.MAX_TTL_SECONDS,
            WhspProtocol.MAX_TTL_CEILING_SECONDS to WhspProtocol.MAX_TTL_SECONDS,
        )
        kept.forEach { (asked, seconds) ->
            val response = publish(asked)
            assertEquals(HttpStatusCode.Accepted, response.status)
            val message = response.body<RelayMessage>()
            assertEquals(seconds * 1000L, assertNotNull(message.expiresAtMs) - message.createdAtMs, "asked for $asked")
        }
    }

    @Test
    fun `a ttl too large for a whole number type is shortened like any long one`() = withServer { _, client ->
        val owned = client.ownedTopic()
        suspend fun publish(ttl: String) = client.post("/v1/topics/${owned.topicId}") {
            json()
            setBody("""{"version":1,"ciphertext":"c","ttl_seconds":$ttl}""")
        }
        for (huge in listOf("2147483648", "99999999999999999999999")) {
            val response = publish(huge)
            assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
            val message = response.body<RelayMessage>()
            assertEquals(WhspProtocol.MAX_TTL_SECONDS * 1000L, assertNotNull(message.expiresAtMs) - message.createdAtMs, huge)
        }
        publish("-99999999999999999999999").assertError(HttpStatusCode.BadRequest, "bad_ttl")
        listOf("\"1d\"", "3600.5", "true").forEach { publish(it).assertError(HttpStatusCode.BadRequest, "bad_request") }
    }

    @Test
    fun `an operator sets the longest ttl with WHSP_MAX_TTL`() {
        val parsed = listOf("1h", "24h", "7d", "14D", "30d", "336h").map(ServerConfig::parseMaxTtl)
        assertEquals(listOf(3_600, 86_400, 604_800, 1_209_600, 2_592_000, 1_209_600), parsed)
        assertEquals(WhspProtocol.MAX_TTL_SECONDS, ServerConfig.parseMaxTtl(null))
        listOf("0h", "31d", "721h", "14", "2w", "d", "").forEach { assertFailsWith<IllegalArgumentException>(it) { ServerConfig.parseMaxTtl(it) } }

        withServer(ServerConfig(maxTtlSeconds = 86_400)) { _, client ->
            val owned = client.ownedTopic()
            suspend fun keptFor(body: String): Long {
                val message = client.post("/v1/topics/${owned.topicId}") {
                    json()
                    setBody(body)
                }.body<RelayMessage>()
                return (assertNotNull(message.expiresAtMs) - message.createdAtMs) / 1000
            }
            assertEquals(43_200, keptFor("""{"version":1,"ciphertext":"c","ttl_seconds":43200}"""))
            assertEquals(86_400, keptFor("""{"version":1,"ciphertext":"c","ttl_seconds":259200}"""))
            // No lifetime asked: three days, shortened to this server's day.
            assertEquals(86_400, keptFor("""{"version":1,"ciphertext":"c"}"""))
        }
    }
}
