package dev.whsp.server

import dev.whsp.core.HealthStatus
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.WhspCrypto
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RelayServerTest {
    @Test
    fun blindRelayStoresOpaqueCiphertextAndSupportsSinceCursor() = testApplication {
        application {
            whspModule(RelayStore())
        }

        val client = createClient {
            install(ContentNegotiation) { json(whspJson) }
        }

        val health = client.get("/health")
        assertEquals(HttpStatusCode.OK, health.status)
        assertEquals("ok", health.body<HealthStatus>().status)

        val kp = WhspCrypto.generateTopicKeyPair()
        val p1 = NotificationPayload(title = "Deploy 1", body = "Production v1.0.0 healthy", priority = 4)
        val p2 = NotificationPayload(title = "Deploy 2", body = "Production v1.0.1 healthy", priority = 3)

        val resp1 = client.post("/v1/topics/${kp.topicId}") {
            contentType(ContentType.Application.Json)
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p1), priority = 4))
        }
        assertEquals(HttpStatusCode.Accepted, resp1.status)
        val rawBody = resp1.bodyAsText()
        assertFalse(rawBody.contains("Deploy 1"))
        assertFalse(rawBody.contains("Production v1.0.0"))
        val msg1 = whspJson.decodeFromString<RelayMessage>(rawBody)

        val resp2 = client.post("/v1/topics/${kp.topicId}") {
            contentType(ContentType.Application.Json)
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p2), priority = 3))
        }
        assertEquals(HttpStatusCode.Accepted, resp2.status)

        val allStored = client.get("/v1/topics/${kp.topicId}/messages").body<List<RelayMessage>>()
        assertEquals(2, allStored.size)
        assertEquals(p1, WhspCrypto.open(kp.privateKey, kp.topicId, allStored[0].ciphertext))
        assertEquals(p2, WhspCrypto.open(kp.privateKey, kp.topicId, allStored[1].ciphertext))

        val delta = client.get("/v1/topics/${kp.topicId}/messages?since=${msg1.id}").body<List<RelayMessage>>()
        assertEquals(1, delta.size)
        assertEquals(p2, WhspCrypto.open(kp.privateKey, kp.topicId, delta[0].ciphertext))
    }

    @Test
    fun relayStoreReplaysAndStreamsLiveMessages() = runTest {
        val store = RelayStore()
        val kp = WhspCrypto.generateTopicKeyPair()
        val p1 = NotificationPayload(body = "Buffered alert")
        val p2 = NotificationPayload(body = "Live alert")

        store.publish(kp.topicId, PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p1)))
        val (replay, feed) = store.subscribe(kp.topicId)
        assertEquals(1, replay.size)
        assertEquals(p1, WhspCrypto.open(kp.privateKey, kp.topicId, replay.first().ciphertext))

        val nextMessageDeferred = async(start = CoroutineStart.UNDISPATCHED) { feed.first() }
        store.publish(kp.topicId, PublishEnvelope(ciphertext = WhspCrypto.seal(kp.publicKey, p2)))
        val liveMsg = nextMessageDeferred.await()
        assertEquals(p2, WhspCrypto.open(kp.privateKey, kp.topicId, liveMsg.ciphertext))
    }

    @Test
    fun rejectsMalformedTopicId() = testApplication {
        application { whspModule(RelayStore()) }
        val resp = client.post("/v1/topics/bad") {
            contentType(ContentType.Application.Json)
            setBody("""{"version":1,"ciphertext":"abc"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, resp.status)
    }
}
