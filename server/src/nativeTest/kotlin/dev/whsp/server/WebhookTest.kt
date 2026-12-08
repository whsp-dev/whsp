package dev.whsp.server

import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WebhookTokenResponse
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.runBlocking
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Webhook topics (docs/PROTOCOL.md §1, §3 Webhooks, §4): registering with a kind, posting to the URL, rotating, and the setting. */
class WebhookTest {
    @Test
    fun `a webhook topic registers with its key and gets its token only when new`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        assertTrue(hook.startsWith(WhspProtocol.HOOK_PREFIX) && hook.length > WhspProtocol.HOOK_PREFIX.length + 40, hook)
        val again = client.put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token) }
        assertEquals(HttpStatusCode.NoContent, again.status)
        assertEquals("", again.bodyAsText())
    }

    @Test
    fun `a posted json body is sealed with via and opens with the topic's secret key`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        val posted = client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody("""{"title":"Front door opened","body":"Opened at 21:04","priority":4,"tags":["door"],"ttl_seconds":7200}""")
        }
        assertEquals(HttpStatusCode.Accepted, posted.status, posted.bodyAsText())
        val message = posted.body<RelayMessage>()
        assertEquals(4, message.priority)
        assertEquals(message.createdAtMs + 7_200_000L, message.expiresAtMs)
        val stored = client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>().single()
        val payload = WhspCrypto.open(keys.privateKey, keys.topicId, stored.ciphertext)
        val expected = NotificationPayload(title = "Front door opened", body = "Opened at 21:04", priority = 4, tags = listOf("door"))
        assertEquals(expected, payload.copy(sentAtMs = null, via = null))
        assertEquals(NotificationPayload.VIA_WEBHOOK, payload.via)
    }

    @Test
    fun `plain text is the body and text plain is never parsed`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        client.post("/v1/hook/$hook") { setBody("Laundry done\n") }
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Text.Plain)
            setBody("""{"title":"not a title"}""")
        }
        val bodies = client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>()
            .map { WhspCrypto.open(keys.privateKey, keys.topicId, it.ciphertext).body }
        assertEquals(listOf("Laundry done", """{"title":"not a title"}"""), bodies)
    }

    @Test
    fun `a body that doesn't fit is bad_payload and one too large is payload_too_large`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody("""{"body":"Hi","priority":"high"}""")
        }.assertError(HttpStatusCode.BadRequest, "bad_payload")
        // As curl -d sends it: labelled a form, read as JSON.
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("""{"body":"Hi","ttl_seconds":60}""")
        }.assertError(HttpStatusCode.BadRequest, "bad_ttl")
        client.post("/v1/hook/$hook") { setBody("x".repeat(WhspProtocol.MAX_WEBHOOK_BODY_BYTES + 1)) }
            .assertError(HttpStatusCode.PayloadTooLarge, "payload_too_large")
        // Streamed with no Content-Length, as a chunked body comes: refused all the same, after reading only past the cap.
        client.post("/v1/hook/$hook") {
            setBody(
                object : OutgoingContent.WriteChannelContent() {
                    override suspend fun writeTo(channel: ByteWriteChannel) {
                        repeat(64) { channel.writeFully(ByteArray(16 * 1024) { 'x'.code.toByte() }) }
                    }
                },
            )
        }.assertError(HttpStatusCode.PayloadTooLarge, "payload_too_large")
        assertEquals(emptyList(), client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>())
    }

    @Test
    fun `a new token stops the old url at once`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val old = client.registerWebhook(token, keys)
        val rotated = client.post("/v1/account/topics/${keys.topicId}/webhook-token") { bearer(token) }
        assertEquals(HttpStatusCode.OK, rotated.status)
        val new = rotated.body<WebhookTokenResponse>().webhookToken
        assertTrue(new != old)
        client.post("/v1/hook/$old") { setBody("Hi") }.assertError(HttpStatusCode.NotFound, "unknown_topic")
        assertEquals(HttpStatusCode.Accepted, client.post("/v1/hook/$new") { setBody("Hi") }.status)
        client.post("/v1/hook/whsp_hook_made-up") { setBody("Hi") }.assertError(HttpStatusCode.NotFound, "unknown_topic")
    }

    @Test
    fun `only the account holding a webhook topic gives it a new token`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        client.registerWebhook(token, keys)
        val (other, _) = client.signUp("other@example.com")
        client.post("/v1/account/topics/${keys.topicId}/webhook-token") { bearer(other) }.assertError(HttpStatusCode.NotFound, "unknown_topic")
        val sealed = client.registerAnother(token)
        client.post("/v1/account/topics/${sealed.topicId}/webhook-token") { bearer(token) }
            .assertError(HttpStatusCode.Conflict, "wrong_topic_kind")
    }

    @Test
    fun `the sealed route refuses a webhook topic and registering the other kind is wrong_topic_kind`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        client.registerWebhook(token, keys)
        client.post("/v1/topics/${keys.topicId}") {
            json()
            setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(keys.publicKey, NotificationPayload(body = "Hi"))))
        }.assertError(HttpStatusCode.Conflict, "wrong_topic_kind")
        client.put("/v1/account/topics/${keys.topicId}") { bearer(token) }.assertError(HttpStatusCode.Conflict, "wrong_topic_kind")
        val sealed = client.registerAnother(token)
        client.put("/v1/account/topics/${sealed.topicId}") { webhookBody(sealed.keys, token) }
            .assertError(HttpStatusCode.Conflict, "wrong_topic_kind")
        val explicit = client.put("/v1/account/topics/${sealed.topicId}") {
            bearer(token)
            json()
            setBody(TopicRegistration(kind = TopicKind.SEALED))
        }
        assertEquals(HttpStatusCode.NoContent, explicit.status)
    }

    @Test
    fun `a webhook topic's key must be its own`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val stranger = WhspCrypto.generateTopicKeyPair()
        client.put("/v1/account/topics/${keys.topicId}") { webhookBody(stranger, token) }.assertError(HttpStatusCode.BadRequest, "bad_key")
        // 65 bytes off the curve derive an id like any others, but nothing could ever be sealed to them.
        val offCurve = WhspProtocol.PUB_PREFIX + Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(byteArrayOf(4) + ByteArray(64))
        val offCurveId = WhspCrypto.deriveTopicIdFromPublic(offCurve)
        client.put("/v1/account/topics/$offCurveId") {
            bearer(token)
            json()
            setBody(TopicRegistration(TopicKind.WEBHOOK, offCurve))
        }.assertError(HttpStatusCode.BadRequest, "bad_key")
        client.put("/v1/account/topics/${keys.topicId}") {
            bearer(token)
            json()
            setBody(TopicRegistration(kind = TopicKind.WEBHOOK))
        }.assertError(HttpStatusCode.BadRequest, "bad_key")
        client.put("/v1/account/topics/${keys.topicId}") {
            bearer(token)
            json()
            setBody("""{"kind":"carrier pigeon"}""")
        }.assertError(HttpStatusCode.BadRequest, "bad_request")
    }

    @Test
    fun `the server keeps only the token's hash and the topic's public key`() = withServer { services, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        val row = services.database.q.topicById(keys.topicId).executeAsOne()
        assertEquals(TopicKind.WEBHOOK to keys.publicKey, row.kind to row.public_key)
        val hash = services.database.query("SELECT hex(webhook_token_hash) FROM topic WHERE id = ?", keys.topicId).single().single()
        assertEquals(ServerCrypto.sha256(hook.encodeToByteArray()).hex().uppercase(), hash)
        val everything = services.database.query("SELECT quote(id) || quote(account_id) || quote(kind) || quote(public_key) FROM topic")
        assertTrue(everything.none { hook in it.single().orEmpty() })
    }

    @Test
    fun `with webhooks off none is made and none takes a message`() {
        val database = WhspDatabase.inMemory()
        try {
            runBlocking {
                val keys = WhspCrypto.generateTopicKeyPair()
                val on = RelayStore(database)
                on.registerForTest(database, WhspCrypto.generateTopicKeyPair().topicId)
                val hook = assertNotNullToken(on.register("acct-test", keys.topicId, TopicRegistration(TopicKind.WEBHOOK, keys.publicKey)))
                val off = RelayStore(database, allowWebhooks = false)
                val unknown = assertFailsWith<ApiException> { off.publishWebhook(hook, "Hi".encodeToByteArray(), null) }
                assertEquals("unknown_topic", unknown.code)
                val another = WhspCrypto.generateTopicKeyPair()
                val refused = assertFailsWith<ApiException> {
                    off.register("acct-test", another.topicId, TopicRegistration(TopicKind.WEBHOOK, another.publicKey))
                }
                assertEquals("webhooks_disabled", refused.code)
                on.publishWebhook(hook, "Hi".encodeToByteArray(), null)
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun `the config says whether webhooks are on`() = withServer(ServerConfig(allowWebhooks = false)) { _, client ->
        assertEquals(false, client.get("/v1/config").body<ServerPublicConfig>().allowWebhooks)
        val (token, keys) = client.signUp()
        client.put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token) }.assertError(HttpStatusCode.Forbidden, "webhooks_disabled")
    }

    @Test
    fun `a webhook post counts against the account's day`() = withServer(ServerConfig(dailyMessages = 1)) { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        assertEquals(HttpStatusCode.Accepted, client.post("/v1/hook/$hook") { setBody("one") }.status)
        client.post("/v1/hook/$hook") { setBody("two") }.assertError(HttpStatusCode.Forbidden, "daily_limit")
    }

    private fun assertNotNullToken(registered: Registered): String {
        assertTrue(registered.created)
        return registered.webhookToken ?: error("a new webhook topic gets its token")
    }

    private suspend fun HttpClient.signUp(email: String = "owner@example.com"): Pair<String, TopicKeyPair> {
        val session = post("/v1/auth/signup") {
            json()
            setBody(testAccount(email).request)
        }.body<AuthSessionResponse>()
        return session.token to WhspCrypto.generateTopicKeyPair()
    }

    private suspend fun HttpClient.registerWebhook(token: String, keys: TopicKeyPair): String {
        val response: HttpResponse = put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token) }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return response.body<WebhookTokenResponse>().webhookToken
    }

    private fun HttpRequestBuilder.webhookBody(keys: TopicKeyPair, token: String) {
        bearer(token)
        json()
        setBody(TopicRegistration(TopicKind.WEBHOOK, keys.publicKey))
    }

    private fun ByteArray.hex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
