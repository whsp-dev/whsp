package dev.whsp.client

import dev.whsp.core.AccountTopic
import dev.whsp.core.TopicKind
import dev.whsp.core.WhspCrypto
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Webhook topics through the client: registering one with its key and the token the client made, its URL, a new token, the topic
 * list, and the refusals (docs/PROTOCOL.md §4).
 */
class WebhookTopicsTest {
    @Test
    fun `a webhook topic registers with its token once and its url takes a post`() = withRelay { relay ->
        val token = relay.signUp()
        val keys = WhspCrypto.generateTopicKeyPair()
        val hook = WhspCrypto.newWebhookToken()
        val revision = relay.account.vault(token).revision
        assertTrue(relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey, hook, revision))
        assertFalse(relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey, hook, revision), "held already")
        val url = relay.account.webhookUrl(hook)
        assertEquals(relay.server.http + "/v1/hook/" + hook, url)
        val posted = relay.http.post(url) { setBody(TextContent("""{"title":"Door"}""", ContentType.Application.Json)) }
        assertEquals(200, posted.status.value, posted.bodyAsText())
        val stored = relay.relay.history(keys.topicId).single()
        assertEquals("webhook", WhspCrypto.open(keys.privateKey, keys.topicId, stored.ciphertext).via)
        assertEquals(
            listOf(AccountTopic(keys.topicId, TopicKind.WEBHOOK, WhspCrypto.webhookTokenHash(hook))),
            relay.account.topics(token),
        )
    }

    @Test
    fun `a new token replaces the old and a sealed topic has none`() = withRelay { relay ->
        val token = relay.signUp()
        val keys = WhspCrypto.generateTopicKeyPair()
        val first = WhspCrypto.newWebhookToken()
        val revision = relay.account.vault(token).revision
        relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey, first, revision)
        val second = WhspCrypto.newWebhookToken()
        relay.account.setWebhookToken(token, keys.topicId, second, revision)
        relay.account.setWebhookToken(token, keys.topicId, second, revision)
        val old = relay.http.post(relay.account.webhookUrl(first)) { setBody(TextContent("Hi", ContentType.Text.Plain)) }
        assertEquals(404, old.status.value)
        val differs = assertFailsWith<ServerRefusal> { relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey, first, revision) }
        assertEquals(ErrorCode.WEBHOOK_TOKEN_DIFFERS, differs.code)

        val sealed = relay.topic(token)
        val refused = assertFailsWith<ServerRefusal> { relay.account.setWebhookToken(token, sealed, WhspCrypto.newWebhookToken(), revision) }
        assertEquals(ErrorCode.WRONG_TOPIC_KIND, refused.code)
        val other = assertFailsWith<ServerRefusal> {
            relay.account.registerWebhookTopic(token, sealed, keys.publicKey, WhspCrypto.newWebhookToken(), revision)
        }
        assertEquals(ErrorCode.BAD_KEY, other.code)
    }

    @Test
    fun `a post to a webhook url from the client arrives sealed with its title priority and lifetime`() = withRelay { relay ->
        val token = relay.signUp()
        val keys = WhspCrypto.generateTopicKeyPair()
        val hook = WhspCrypto.newWebhookToken()
        relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey, hook, relay.account.vault(token).revision)
        val posted = relay.relay.publishWebhook(hook, title = "Door", body = "Opened", priority = 4, ttlSeconds = 3_600)
        val stored = relay.relay.history(keys.topicId).single()
        assertEquals(stored.id, posted.id)
        assertEquals(3_600_000L, posted.expiresAtMs - stored.createdAtMs, "kept the hour asked for")
        val opened = WhspCrypto.open(keys.privateKey, keys.topicId, stored.ciphertext)
        assertEquals(listOf("Door", "Opened", 4, "webhook"), listOf(opened.title, opened.body, opened.priority, opened.via))
        val gone = assertFailsWith<ServerRefusal> { relay.relay.publishWebhook(hook + "x", null, "Hi", 3) }
        assertEquals(ErrorCode.UNKNOWN_TOPIC, gone.code)
    }
}
