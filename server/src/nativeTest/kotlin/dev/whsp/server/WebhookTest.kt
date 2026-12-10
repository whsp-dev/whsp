package dev.whsp.server

import dev.whsp.core.AccountTopic
import dev.whsp.core.AccountTopicsResponse
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WebhookReceipt
import dev.whsp.core.WebhookTokenUpdate
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Webhook topics (docs/PROTOCOL.md §1, §3 Webhooks, §4): registering with a kind and a client's token, posting to the URL, new tokens. */
class WebhookTest {
    @Test
    fun `a webhook topic registers with the token its client made and again changes nothing`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$hook") { setBody("Hi") }.status)
        val again = client.put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token, hook, client.vaultRevision(token)) }
        assertEquals(HttpStatusCode.NoContent, again.status)
        assertEquals("", again.bodyAsText())
        // Another token for a topic that has one goes to the token route, never here.
        client.put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token, WhspCrypto.newWebhookToken(), client.vaultRevision(token)) }
            .assertError(HttpStatusCode.Conflict, "webhook_token_differs")
        assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$hook") { setBody("Hi") }.status)
    }

    @Test
    fun `a token is only taken from the newest vault`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val read = client.vaultRevision(token)
        client.bumpVault(token)
        // A device that read the vault before another saved it holds what may be an old token.
        val hook = WhspCrypto.newWebhookToken()
        client.put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token, hook, read) }.assertError(HttpStatusCode.Conflict, "vault_conflict")
        client.put("/v1/account/topics/${keys.topicId}") {
            bearer(token)
            json()
            setBody(TopicRegistration(TopicKind.WEBHOOK, keys.publicKey, webhookToken = hook))
        }.assertError(HttpStatusCode.BadRequest, "bad_request")
        client.registerWebhook(token, keys, hook)
        val stale = client.vaultRevision(token)
        client.bumpVault(token)
        client.post("/v1/account/topics/${keys.topicId}/webhook-token") { tokenBody(token, WhspCrypto.newWebhookToken(), stale) }
            .assertError(HttpStatusCode.Conflict, "vault_conflict")
        assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$hook") { setBody("Hi") }.status, "the token stayed")
    }

    @Test
    fun `sending the token a topic already has is fine from a stale vault`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        val stale = client.vaultRevision(token)
        client.bumpVault(token)
        // A client that isn't sure the server heard sends what it holds again; nothing would change, so nothing is checked.
        val registered = client.put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token, hook, stale) }
        assertEquals(HttpStatusCode.NoContent, registered.status, registered.bodyAsText())
        val set = client.post("/v1/account/topics/${keys.topicId}/webhook-token") { tokenBody(token, hook, stale) }
        assertEquals(HttpStatusCode.NoContent, set.status, set.bodyAsText())
        // Another token from the same stale vault is still refused.
        client.post("/v1/account/topics/${keys.topicId}/webhook-token") { tokenBody(token, WhspCrypto.newWebhookToken(), stale) }
            .assertError(HttpStatusCode.Conflict, "vault_conflict")
        assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$hook") { setBody("Hi") }.status)
    }

    @Test
    fun `a token is the prefix and 32 bytes and never another topic's`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val revision = client.vaultRevision(token)
        listOf(null, "whsp_hook_short", "whsp_tok_" + WhspCrypto.newWebhookToken().removePrefix(WhspProtocol.HOOK_PREFIX)).forEach {
            client.put("/v1/account/topics/${keys.topicId}") {
                bearer(token)
                json()
                setBody(TopicRegistration(TopicKind.WEBHOOK, keys.publicKey, webhookToken = it, vaultRevision = revision))
            }.assertError(HttpStatusCode.BadRequest, "bad_webhook_token")
        }
        val hook = client.registerWebhook(token, keys)
        val second = WhspCrypto.generateTopicKeyPair()
        client.put("/v1/account/topics/${second.topicId}") { webhookBody(second, token, hook, client.vaultRevision(token)) }
            .assertError(HttpStatusCode.Conflict, "webhook_token_taken")
        val own = client.registerWebhook(token, second)
        client.post("/v1/account/topics/${second.topicId}/webhook-token") { tokenBody(token, hook, client.vaultRevision(token)) }
            .assertError(HttpStatusCode.Conflict, "webhook_token_taken")
        client.post("/v1/account/topics/${keys.topicId}/webhook-token") { tokenBody(token, "whsp_hook_short", client.vaultRevision(token)) }
            .assertError(HttpStatusCode.BadRequest, "bad_webhook_token")
        assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$own") { setBody("Hi") }.status)
    }

    @Test
    fun `the topic list gives each topic's kind and a webhook token's hash to its account only`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val sealed = client.registerAnother(token)
        val hook = client.registerWebhook(token, keys)
        val listed = client.get("/v1/account/topics") { bearer(token) }.body<AccountTopicsResponse>().topics
        assertEquals(
            setOf(AccountTopic(sealed.topicId, TopicKind.SEALED), AccountTopic(keys.topicId, TopicKind.WEBHOOK, WhspCrypto.webhookTokenHash(hook))),
            listed.toSet(),
        )
        val text = client.get("/v1/account/topics") { bearer(token) }.bodyAsText()
        assertTrue(hook !in text, "never the token itself")
        val (other, _) = client.signUp("other@example.com")
        assertEquals(emptyList(), client.get("/v1/account/topics") { bearer(other) }.body<AccountTopicsResponse>().topics)
        client.get("/v1/account/topics").assertError(HttpStatusCode.Unauthorized, "invalid_token")
    }

    @Test
    fun `a posted json body is sealed with via and opens with the topic's secret key`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        val posted = client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody("""{"title":"Front door opened","body":"Opened at 21:04","priority":4,"tags":["door"],"ttl_seconds":7200}""")
        }
        assertEquals(HttpStatusCode.OK, posted.status, posted.bodyAsText())
        // Only the id and when it runs out: the stored message's ciphertext and topic id are nothing a sender needs.
        assertEquals(setOf("id", "expires_at_ms"), Json.parseToJsonElement(posted.bodyAsText()).jsonObject.keys)
        val receipt = posted.body<WebhookReceipt>()
        val stored = client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>().single()
        assertEquals(stored.id, receipt.id)
        assertEquals(4, stored.priority)
        assertEquals(stored.createdAtMs + 7_200_000L, receipt.expiresAtMs)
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
    fun `an ntfy sender's json and headers arrive by put or post with a trailing slash or a topic after the token`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        // As Uptime Kuma's ntfy provider posts it: ntfy's field names, a topic and markdown this server doesn't use.
        val kuma = client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody("""{"topic":"x","title":"Web Down","message":"timeout","priority":5,"click":"https://example.com","markdown":true}""")
        }
        assertEquals(HttpStatusCode.OK, kuma.status, kuma.bodyAsText())
        // As Woodpecker's ntfy plugin sends it: PUT, the text as the body and the rest in headers.
        val woodpecker = client.put("/v1/hook/$hook/") {
            header("Title", "Build failed")
            header("X-Priority", "high")
            header("Tags", "ci,red")
            setBody("main #42")
        }
        assertEquals(HttpStatusCode.OK, woodpecker.status, woodpecker.bodyAsText())
        // As Node-RED's ntfy node sends it, given the URL as the server and a word as the topic: server + "/" + topic.
        val nodeRed = client.post("/v1/hook/$hook/whsp") { setBody("Washer done") }
        assertEquals(HttpStatusCode.OK, nodeRed.status, nodeRed.bodyAsText())
        client.post("/v1/hook/$hook/whsp/more") { setBody("Hi") }.let { assertEquals(HttpStatusCode.NotFound, it.status) }
        val opened = client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>()
            .map { WhspCrypto.open(keys.privateKey, keys.topicId, it.ciphertext).copy(sentAtMs = null, via = null) }
        val expected = listOf(
            NotificationPayload(title = "Web Down", body = "timeout", priority = 5, clickUrl = "https://example.com"),
            NotificationPayload(title = "Build failed", body = "main #42", priority = 4, tags = listOf("ci", "red")),
            NotificationPayload(body = "Washer done"),
        )
        assertEquals(expected, opened)
        client.post("/v1/hook/$hook") {
            header("X-Priority", "loud")
            setBody("Hi")
        }.assertError(HttpStatusCode.BadRequest, "bad_payload")
    }

    @Test
    fun `a template named on the url reads a service's own json and an unknown one is bad_template`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        // As Alertmanager posts it: no title or body of the documented shape, refused without the template.
        val alert = """{"version":"4","status":"firing","receiver":"ops","alerts":[{"status":"firing","labels":{"alertname":"DiskFull",""" +
            """"severity":"critical"},"annotations":{"summary":"The disk is full"}}],"commonLabels":{"alertname":"DiskFull","severity":"critical"}}"""
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody(alert)
        }.assertError(HttpStatusCode.BadRequest, "bad_payload")
        val posted = client.post("/v1/hook/$hook/whsp?template=Alertmanager") {
            contentType(ContentType.Application.Json)
            setBody(alert)
        }
        assertEquals(HttpStatusCode.OK, posted.status, posted.bodyAsText())
        val stored = client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>().single()
        assertEquals(5, stored.priority)
        val expected = NotificationPayload(title = "[FIRING:1] DiskFull", body = "The disk is full", priority = 5, tags = listOf("critical"))
        assertEquals(expected, WhspCrypto.open(keys.privateKey, keys.topicId, stored.ciphertext).copy(sentAtMs = null, via = null))
        client.post("/v1/hook/$hook?template=jenkins") { setBody(alert) }.assertError(HttpStatusCode.BadRequest, "bad_template")
        // Other parameters are never read, as before.
        client.post("/v1/hook/$hook?title=x") { setBody("Hi") }.let { assertEquals(HttpStatusCode.OK, it.status) }
    }

    @Test
    fun `a url naming a template takes get as diun sends it and without one get is refused`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        // As Diun sends it by default: GET, the JSON as the body, no Content-Type.
        val diun = """{"diun_version":"4.24.0","hostname":"myserver","status":"update","provider":"docker","image":"docker.io/library/nginx:latest"}"""
        val got = client.get("/v1/hook/$hook?template=diun") { setBody(diun) }
        assertEquals(HttpStatusCode.OK, got.status, got.bodyAsText())
        val payload = WhspCrypto.open(
            keys.privateKey,
            keys.topicId,
            client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>().single().ciphertext,
        )
        assertEquals("docker.io/library/nginx:latest has been updated", payload.title)
        // A link preview fetching the bare URL reaches nothing.
        client.get("/v1/hook/$hook").assertError(HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a url naming a template takes a service's long json up to a megabyte`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        // As GitHub's events are: the message in a few fields, the repository and its owner repeated around it.
        val filler = "x".repeat(WhspProtocol.MAX_WEBHOOK_BODY_BYTES * 3)
        val long = """{"zen":"Keep it logically awesome.","hook_id":1,"repository":{"full_name":"acme/app","description":"$filler"}}"""
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody(long)
        }.assertError(HttpStatusCode.PayloadTooLarge, "payload_too_large")
        val posted = client.post("/v1/hook/$hook?template=github") {
            contentType(ContentType.Application.Json)
            header("X-GitHub-Event", "ping")
            setBody(long)
        }
        assertEquals(HttpStatusCode.OK, posted.status, posted.bodyAsText())
        client.post("/v1/hook/$hook?template=github") {
            contentType(ContentType.Application.Json)
            setBody("x".repeat(WhspProtocol.MAX_TEMPLATE_BODY_BYTES + 1))
        }.assertError(HttpStatusCode.PayloadTooLarge, "payload_too_large")
        assertEquals(1, client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>().size)
    }

    @Test
    fun `a ttl too large for a whole number type is kept for the longest as on the sealed route`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        val posted = client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody("""{"body":"Hi","ttl_seconds":99999999999999999999999}""")
        }
        assertEquals(HttpStatusCode.OK, posted.status, posted.bodyAsText())
        val message = client.get("/v1/topics/${keys.topicId}/messages").body<List<RelayMessage>>().single()
        assertEquals(WhspProtocol.MAX_TTL_SECONDS * 1000L, assertNotNull(message.expiresAtMs) - message.createdAtMs)
    }

    @Test
    fun `a body that doesn't fit is bad_payload and one too large is payload_too_large`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody("""{"body":"Hi","priority":"loud"}""")
        }.assertError(HttpStatusCode.BadRequest, "bad_payload")
        // As curl -d sends it: labelled a form, read as JSON.
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("""{"body":"Hi","ttl_seconds":60}""")
        }.assertError(HttpStatusCode.BadRequest, "bad_ttl")
        client.post("/v1/hook/$hook") {
            contentType(ContentType.Application.Json)
            setBody("""{"body":"Hi","ttl_seconds":-99999999999999999999999}""")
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
        val new = WhspCrypto.newWebhookToken()
        repeat(2) {
            // Sent again, as a client unsure the server heard does: nothing changes.
            val set = client.post("/v1/account/topics/${keys.topicId}/webhook-token") { tokenBody(token, new, client.vaultRevision(token)) }
            assertEquals(HttpStatusCode.NoContent, set.status, set.bodyAsText())
        }
        val stopped = client.post("/v1/hook/$old") { setBody("Hi") }
        stopped.assertError(HttpStatusCode.NotFound, "unknown_topic")
        // Said of the URL, not of signing in: whoever posts to a replaced URL has no session to sign in with.
        assertTrue("replaced" in stopped.body<RelayError>().message, stopped.bodyAsText())
        assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$new") { setBody("Hi") }.status)
        client.post("/v1/hook/whsp_hook_made-up") { setBody("Hi") }.assertError(HttpStatusCode.NotFound, "unknown_topic")
    }

    @Test
    fun `only the account holding a webhook topic gives it a new token`() = withServer { _, client ->
        val (token, keys) = client.signUp()
        client.registerWebhook(token, keys)
        val (other, _) = client.signUp("other@example.com")
        client.post("/v1/account/topics/${keys.topicId}/webhook-token") { tokenBody(other, WhspCrypto.newWebhookToken(), client.vaultRevision(other)) }
            .assertError(HttpStatusCode.NotFound, "unknown_topic")
        val sealed = client.registerAnother(token)
        client.post("/v1/account/topics/${sealed.topicId}/webhook-token") { tokenBody(token, WhspCrypto.newWebhookToken(), client.vaultRevision(token)) }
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
        client.put("/v1/account/topics/${sealed.topicId}") { webhookBody(sealed.keys, token, WhspCrypto.newWebhookToken(), client.vaultRevision(token)) }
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
        val revision = client.vaultRevision(token)
        client.put("/v1/account/topics/${keys.topicId}") { webhookBody(stranger, token, WhspCrypto.newWebhookToken(), revision) }
            .assertError(HttpStatusCode.BadRequest, "bad_key")
        // 65 bytes off the curve derive an id like any others, but nothing could ever be sealed to them.
        val offCurve = WhspProtocol.PUB_PREFIX + Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(byteArrayOf(4) + ByteArray(64))
        val offCurveId = WhspCrypto.deriveTopicIdFromPublic(offCurve)
        client.put("/v1/account/topics/$offCurveId") {
            bearer(token)
            json()
            setBody(TopicRegistration(TopicKind.WEBHOOK, offCurve, WhspCrypto.newWebhookToken(), revision))
        }.assertError(HttpStatusCode.BadRequest, "bad_key")
        client.put("/v1/account/topics/${keys.topicId}") {
            bearer(token)
            json()
            setBody(TopicRegistration(kind = TopicKind.WEBHOOK, webhookToken = WhspCrypto.newWebhookToken(), vaultRevision = revision))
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
    fun `a webhook post counts against the account's day`() = withServer(ServerConfig(dailyMessages = 1)) { _, client ->
        val (token, keys) = client.signUp()
        val hook = client.registerWebhook(token, keys)
        assertEquals(HttpStatusCode.OK, client.post("/v1/hook/$hook") { setBody("one") }.status)
        client.post("/v1/hook/$hook") { setBody("two") }.assertError(HttpStatusCode.Forbidden, "daily_limit")
    }

    private suspend fun HttpClient.signUp(email: String = "owner@example.com"): Pair<String, TopicKeyPair> {
        val session = post("/v1/auth/signup") {
            json()
            setBody(testAccount(email).request)
        }.body<AuthSessionResponse>()
        return session.token to WhspCrypto.generateTopicKeyPair()
    }

    /** Registers [keys]' topic as a webhook topic with [hook], a token made as a client makes one, and returns it. */
    private suspend fun HttpClient.registerWebhook(token: String, keys: TopicKeyPair, hook: String = WhspCrypto.newWebhookToken()): String {
        val response: HttpResponse = put("/v1/account/topics/${keys.topicId}") { webhookBody(keys, token, hook, vaultRevision(token)) }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        assertEquals("", response.bodyAsText(), "the client made the token: the server sends none")
        return hook
    }

    private suspend fun HttpClient.vaultRevision(token: String): Long = get("/v1/account/vault") { bearer(token) }.body<EncryptedVaultRecord>().revision

    /** Saves the vault unchanged, as another device saving it does: its revision goes up. */
    private suspend fun HttpClient.bumpVault(token: String) {
        val current = get("/v1/account/vault") { bearer(token) }.body<EncryptedVaultRecord>()
        val saved = put("/v1/account/vault") {
            bearer(token)
            json()
            setBody(PutVaultRequest(expectedRevision = current.revision, encryptedVault = current.encryptedVault))
        }
        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
    }

    private fun HttpRequestBuilder.webhookBody(keys: TopicKeyPair, token: String, hook: String, revision: Long) {
        bearer(token)
        json()
        setBody(TopicRegistration(TopicKind.WEBHOOK, keys.publicKey, hook, revision))
    }

    private fun HttpRequestBuilder.tokenBody(token: String, hook: String, revision: Long) {
        bearer(token)
        json()
        setBody(WebhookTokenUpdate(hook, revision))
    }

    private fun ByteArray.hex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
