package dev.whsp.server

import dev.whsp.core.HealthStatus
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class RelayServerTest {
    @Test
    fun `the relay stores opaque ciphertext and reads after a since cursor`() = withServer { _, client ->
        val health = client.get("/health")
        assertEquals(HttpStatusCode.OK, health.status)
        assertEquals("ok", health.body<HealthStatus>().status)

        val owned = client.ownedTopic()
        val kp = owned.keys
        val p1 = NotificationPayload(title = "Deploy 1", body = "Production v1.0.0 healthy", priority = 4)
        val p2 = NotificationPayload(title = "Deploy 2", body = "Production v1.0.1 healthy", priority = 3)

        val resp1 = client.post("/v1/topics/${kp.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p1), priority = 4))
        }
        assertEquals(HttpStatusCode.Accepted, resp1.status)
        val rawBody = resp1.bodyAsText()
        assertFalse(rawBody.contains("Deploy 1"))
        assertFalse(rawBody.contains("Production v1.0.0"))
        val msg1 = whspJson.decodeFromString<RelayMessage>(rawBody)

        client.post("/v1/topics/${kp.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p2), priority = 3))
        }

        val allStored = client.get("/v1/topics/${kp.topicId}/messages").body<List<RelayMessage>>()
        assertEquals(2, allStored.size)
        assertEquals(p1, WhspCrypto.open(kp.privateKey, kp.topicId, allStored[0].ciphertext))
        assertEquals(p2, WhspCrypto.open(kp.privateKey, kp.topicId, allStored[1].ciphertext))

        val delta = client.get("/v1/topics/${kp.topicId}/messages?since=${msg1.id}").body<List<RelayMessage>>()
        assertEquals(1, delta.size)
        assertEquals(p2, WhspCrypto.open(kp.privateKey, kp.topicId, delta[0].ciphertext))

        assertEquals(HttpStatusCode.NoContent, client.delete("/v1/topics/${kp.topicId}/messages/${msg1.id}") { bearer(owned.token) }.status)
        client.delete("/v1/topics/${kp.topicId}/messages/${msg1.id}") { bearer(owned.token) }.assertError(HttpStatusCode.NotFound, "not_found")
        assertEquals(1, client.get("/v1/topics/${kp.topicId}/messages").body<List<RelayMessage>>().size)
    }

    @Test
    fun `config reports whether sign-up is open and the turnstile site key`() = withServer(
        ServerConfig(allowSignup = false, turnstileSiteKey = "site", turnstileSecret = "secret"),
        captcha = { true },
    ) { _, client ->
        val config = client.get("/v1/config").body<ServerPublicConfig>()
        assertFalse(config.allowSignup)
        assertEquals("site", config.turnstileSiteKey)
    }

    @Test
    fun `a malformed publish is refused with the code for what is wrong`() = withServer { _, client ->
        val bad = client.post("/v1/topics/bad") {
            json()
            setBody("""{"version":1,"ciphertext":"abc"}""")
        }
        bad.assertError(HttpStatusCode.BadRequest, "bad_topic_id")

        val kp = client.ownedTopic().keys
        for ((body, code) in listOf(
            """{"nope":""" to "bad_request",
            """{"version":2,"ciphertext":"abc"}""" to "bad_version",
            """{"version":1,"ciphertext":" "}""" to "bad_ciphertext",
        )) {
            val resp = client.post("/v1/topics/${kp.topicId}") {
                json()
                setBody(body)
            }
            resp.assertError(HttpStatusCode.BadRequest, code)
        }
        val huge = client.post("/v1/topics/${kp.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = "A".repeat(WhspProtocol.MAX_CIPHERTEXT_CHARS + 1)))
        }
        huge.assertError(HttpStatusCode.PayloadTooLarge, "payload_too_large")
    }

    @Test
    fun `a path no route serves is a not_found refusal`() = withServer { _, client ->
        client.get("/v1/nothing-here").assertError(HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a subscriber gets stored messages then live ones`() = runTest {
        val database = WhspDatabase.inMemory()
        try {
            val store = RelayStore(database)
            val kp = WhspCrypto.generateTopicKeyPair()
            store.registerForTest(database, kp.topicId)
            val p1 = NotificationPayload(body = "Buffered alert")
            val p2 = NotificationPayload(body = "Live alert")

            store.publish(kp.topicId, PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p1)))
            val (replay, feed) = store.subscribe(kp.topicId)
            assertEquals(1, replay.size)
            assertEquals(p1, WhspCrypto.open(kp.privateKey, kp.topicId, replay.first().ciphertext))

            val next = async(start = CoroutineStart.UNDISPATCHED) { feed.first() }
            store.publish(kp.topicId, PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p2)))
            assertEquals(p2, WhspCrypto.open(kp.privateKey, kp.topicId, next.await().ciphertext))
        } finally {
            database.close()
        }
    }

    @Test
    fun `messages survive a restart expire and keep the newest per topic`() = runTest {
        val database = WhspDatabase.inMemory()
        try {
            val clock = MutableClock()
            val kp = WhspCrypto.generateTopicKeyPair()
            val first = RelayStore(database, maxMessagesPerTopic = 3, clock = clock)
            first.registerForTest(database, kp.topicId)
            repeat(5) { i -> first.publish(kp.topicId, PublishEnvelope(ciphertext = "c$i", ttlSeconds = 120)) }

            // A new store over the same database (a restart) still has them, trimmed to the newest 3.
            val second = RelayStore(database, maxMessagesPerTopic = 3, clock = clock)
            assertEquals(listOf("c2", "c3", "c4"), second.history(kp.topicId).map { it.ciphertext })

            // TTL below the minimum is raised to 60 s; past expiry, messages vanish from reads and the reaper deletes them.
            second.publish(kp.topicId, PublishEnvelope(ciphertext = "short", ttlSeconds = 1))
            clock.now += 61_000
            assertEquals(listOf("c3", "c4"), second.history(kp.topicId).map { it.ciphertext })
            clock.now += 60_000
            second.reap()
            assertEquals(emptyList(), second.history(kp.topicId))
        } finally {
            database.close()
        }
    }

    @Test
    fun `the relay carries only topics an account registered`() = withServer { _, client ->
        val kp = WhspCrypto.generateTopicKeyPair()
        client.post("/v1/topics/${kp.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, NotificationPayload(body = "hi"))))
        }.assertError(HttpStatusCode.NotFound, "unknown_topic")
        client.get("/v1/topics/${kp.topicId}/messages").assertError(HttpStatusCode.NotFound, "unknown_topic")
    }

    @Test
    fun `a topic id is registered once and only by its account`() = withServer { _, client ->
        val owned = client.ownedTopic()
        assertEquals(HttpStatusCode.NoContent, client.put("/v1/account/topics/${owned.topicId}") { bearer(owned.token) }.status)
        val other = client.ownedTopic("mallory@example.com")
        client.put("/v1/account/topics/${owned.topicId}") { bearer(other.token) }.assertError(HttpStatusCode.Conflict, "topic_taken")
        client.put("/v1/account/topics/${owned.topicId}").assertError(HttpStatusCode.Unauthorized, "invalid_token")
        client.put("/v1/account/topics/nope") { bearer(owned.token) }.assertError(HttpStatusCode.BadRequest, "bad_topic_id")
    }

    @Test
    fun `an account holds a limited number of topics`() = runTest {
        val database = WhspDatabase.inMemory()
        try {
            val store = RelayStore(database, maxTopicsPerAccount = 1)
            store.registerForTest(database, WhspCrypto.generateTopicKeyPair().topicId)
            val refused = assertFailsWith<ApiException> { store.registerForTest(database, WhspCrypto.generateTopicKeyPair().topicId) }
            assertEquals("topic_limit", refused.code)
        } finally {
            database.close()
        }
    }

    @Test
    fun `only the account holding a topic deletes its messages`() = withServer { _, client ->
        val owned = client.ownedTopic()
        val sent = client.post("/v1/topics/${owned.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(owned.keys.publicKey, NotificationPayload(body = "hi"))))
        }.body<RelayMessage>()
        val path = "/v1/topics/${owned.topicId}/messages/${sent.id}"
        client.delete(path).assertError(HttpStatusCode.Unauthorized, "invalid_token")
        val other = client.ownedTopic("mallory@example.com")
        client.delete(path) { bearer(other.token) }.assertError(HttpStatusCode.NotFound, "unknown_topic")
        assertEquals(HttpStatusCode.NoContent, client.delete(path) { bearer(owned.token) }.status)
    }

    @Test
    fun `unregistering a topic deletes its messages and closes it`() = withServer { _, client ->
        val owned = client.ownedTopic()
        client.post("/v1/topics/${owned.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(owned.keys.publicKey, NotificationPayload(body = "hi"))))
        }
        val other = client.ownedTopic("mallory@example.com")
        client.delete("/v1/account/topics/${owned.topicId}") { bearer(other.token) }.assertError(HttpStatusCode.NotFound, "unknown_topic")
        assertEquals(HttpStatusCode.NoContent, client.delete("/v1/account/topics/${owned.topicId}") { bearer(owned.token) }.status)
        client.get("/v1/topics/${owned.topicId}/messages").assertError(HttpStatusCode.NotFound, "unknown_topic")
        client.delete("/v1/account/topics/${owned.topicId}") { bearer(owned.token) }.assertError(HttpStatusCode.NotFound, "unknown_topic")

        // Registered again, it starts empty: the old messages went with it.
        assertEquals(HttpStatusCode.Created, client.put("/v1/account/topics/${owned.topicId}") { bearer(owned.token) }.status)
        assertEquals(emptyList(), client.get("/v1/topics/${owned.topicId}/messages").body<List<RelayMessage>>())
    }
}
