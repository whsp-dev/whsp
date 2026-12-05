package dev.whsp.server

import dev.whsp.core.DeviceRegistration
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

// The wake-ups' fan-out (docs/PROTOCOL.md §4, Push) against the real routes, with a fake push service in place of FCM.

/** A push service that keeps every wake-up it's asked to send and answers with [answer]. */
private class FakeSender(private val answer: suspend (pushToken: String, wakeUp: WakeUp) -> PushResult = { _, _ -> PushResult.Sent }) : PushSender {
    private val mutex = Mutex()
    private val sent = mutableListOf<Pair<String, WakeUp>>()

    override suspend fun send(pushToken: String, wakeUp: WakeUp): PushResult {
        mutex.withLock { sent += pushToken to wakeUp }
        return answer(pushToken, wakeUp)
    }

    suspend fun sent(): List<Pair<String, WakeUp>> = mutex.withLock { sent.toList() }

    suspend fun tokens(): List<String> = sent().map { it.first }.sorted()
}

/** Short windows and retries, so the tests run in milliseconds. */
private val FAST = PushTiming(coalesceMs = 20, attempts = 3, retryBaseMs = 10, retryMaxMs = 200)

private suspend fun HttpClient.device(token: String, deviceId: String, pushToken: String, muted: List<String> = emptyList()) {
    val response = put("/v1/account/devices/$deviceId") {
        bearer(token)
        json()
        setBody(DeviceRegistration(platform = "android", pushToken = pushToken, name = "Pixel", mutedTopicIds = muted))
    }
    assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
}

private suspend fun HttpClient.publish(owned: OwnedTopic, priority: Int = 3, ttlSeconds: Int = 3_600) {
    val response = post("/v1/topics/${owned.topicId}") {
        json()
        setBody(
            PublishEnvelope(ciphertext = WhspCrypto.seal(owned.keys.publicKey, NotificationPayload(body = "hi")), ttlSeconds = ttlSeconds, priority = priority),
        )
    }
    assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
}

private suspend fun WhspServices.idle() = checkNotNull(push).awaitIdle()

class PushTest {
    @Test
    fun `a publish wakes every device of the topic's account and no other`() {
        val sender = FakeSender()
        withServer(clock = MutableClock(), pushSender = sender, pushTiming = FAST) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            val other = client.ownedTopic("grace@example.com")
            client.device(topic.token, "install-0001", "push-1")
            client.device(client.logIn(testAccount("ada@example.com")), "install-0002", "push-2")
            client.device(other.token, "install-0003", "push-3")

            client.publish(topic)
            services.idle()
            assertEquals(listOf("push-1", "push-2"), sender.tokens())
        }
    }

    @Test
    fun `a gone token is deleted after one send`() {
        val sender = FakeSender { token, _ -> if (token == "push-gone") PushResult.Gone else PushResult.Sent }
        withServer(pushSender = sender, pushTiming = FAST) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            client.device(topic.token, "install-0001", "push-gone")
            client.device(topic.token, "install-0002", "push-kept")

            client.publish(topic)
            services.idle()
            assertEquals(listOf("push-kept"), services.devices.targets(services.accountOf(topic)).map { it.pushToken })
            client.publish(topic)
            services.idle()
            assertEquals(listOf("push-gone", "push-kept", "push-kept"), sender.tokens())
        }
    }

    @Test
    fun `muted topics get no wake-up`() {
        val sender = FakeSender()
        withServer(pushSender = sender, pushTiming = FAST) { services, client ->
            val quiet = client.ownedTopic("ada@example.com")
            val loud = client.registerAnother(quiet.token)
            client.device(quiet.token, "install-0001", "push-muting", muted = listOf(quiet.topicId))
            client.device(quiet.token, "install-0002", "push-all")

            client.publish(quiet)
            services.idle()
            assertEquals(listOf("push-all"), sender.tokens())

            client.publish(loud)
            services.idle()
            assertEquals(listOf("push-all", "push-all", "push-muting"), sender.tokens())
        }
    }

    @Test
    fun `a burst coalesces into one wake-up per device`() {
        val sender = FakeSender()
        withServer(pushSender = sender, pushTiming = FAST.copy(coalesceMs = 500)) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            val second = client.registerAnother(topic.token)
            client.device(topic.token, "install-0001", "push-1")
            client.device(topic.token, "install-0002", "push-2", muted = listOf(second.topicId))

            repeat(10) { client.publish(if (it % 2 == 0) topic else second, priority = if (it == 7) 5 else 1) }
            services.idle()
            // The priority 5 went to the second topic, which push-2 muted: its wake-up is the first topic's, normal priority.
            assertEquals(mapOf("push-1" to true, "push-2" to false), sender.sent().associate { (token, wakeUp) -> token to wakeUp.high })
            assertEquals(2, sender.sent().size)
        }
    }

    @Test
    fun `priority 3 and above is high and the ttl is the message's own lifetime`() {
        val sender = FakeSender()
        withServer(clock = MutableClock(), pushSender = sender, pushTiming = FAST) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            client.device(topic.token, "install-0001", "push-1")
            for (priority in 1..5) {
                client.publish(topic, priority = priority, ttlSeconds = 3_600 * priority)
                services.idle()
            }
            assertEquals(
                listOf(WakeUp(false, 3_600), WakeUp(false, 7_200), WakeUp(true, 10_800), WakeUp(true, 14_400), WakeUp(true, 18_000)),
                sender.sent().map { it.second },
            )
        }
    }

    @Test
    fun `a lifetime past 28 days is capped at fcm's longest`() {
        val sender = FakeSender()
        val thirtyDays = 30 * 86_400
        withServer(ServerConfig(maxTtlSeconds = thirtyDays), MutableClock(), pushSender = sender, pushTiming = FAST) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            client.device(topic.token, "install-0001", "push-1")
            client.publish(topic, ttlSeconds = thirtyDays)
            services.idle()
            assertEquals(28L * 86_400, sender.sent().single().second.ttlSeconds)
        }
    }

    @Test
    fun `a failing sender never fails a publish`() {
        var calls = 0
        val sender = FakeSender { _, _ -> if (++calls == 1) error("FCM is down") else PushResult.Sent }
        withServer(pushSender = sender, pushTiming = FAST) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            client.device(topic.token, "install-0001", "push-1")
            client.publish(topic)
            services.idle()
            // The throw was retried, and the second try went.
            assertEquals(listOf("push-1", "push-1"), sender.tokens())
        }
    }

    @Test
    fun `a sender that never answers never holds up a publish`() {
        val sender = FakeSender { _, _ -> awaitCancellation() }
        withServer(pushSender = sender, pushTiming = FAST) { _, client ->
            val topic = client.ownedTopic("ada@example.com")
            client.device(topic.token, "install-0001", "push-1")
            withTimeout(WAIT_MS) { repeat(3) { client.publish(topic) } }
        }
    }

    @Test
    fun `a busy push service is retried after its retry-after`() {
        var calls = 0
        val sender = FakeSender { _, _ -> if (++calls < 3) PushResult.Retry(afterMs = 60) else PushResult.Sent }
        withServer(pushSender = sender, pushTiming = FAST) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            client.device(topic.token, "install-0001", "push-1")
            val started = TimeSource.Monotonic.markNow()
            client.publish(topic)
            services.idle()
            assertEquals(3, sender.sent().size)
            val elapsed = started.elapsedNow().inWholeMilliseconds
            assertTrue(elapsed >= 120, "retried after $elapsed ms, before Retry-After allowed")
        }
    }

    @Test
    fun `a push service that keeps failing is given up on and the device stays`() {
        val sender = FakeSender { _, _ -> PushResult.Retry() }
        withServer(pushSender = sender, pushTiming = FAST) { services, client ->
            val topic = client.ownedTopic("ada@example.com")
            client.device(topic.token, "install-0001", "push-1")
            client.publish(topic)
            services.idle()
            assertEquals(FAST.attempts, sender.sent().size)
            assertEquals(1, services.devices.targets(services.accountOf(topic)).size)
        }
    }
}

/** The account id behind [topic]'s token. */
private fun WhspServices.accountOf(topic: OwnedTopic): String = auth.authenticate("Bearer ${topic.token}").accountId
