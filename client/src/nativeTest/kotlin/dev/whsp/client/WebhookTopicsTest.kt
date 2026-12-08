package dev.whsp.client

import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Webhook topics through the client: registering one with its key, its URL, a new token, and the refusals (docs/PROTOCOL.md §4). */
class WebhookTopicsTest {
    @Test
    fun `a webhook topic gets its token once and its url takes a post`() = withRelay { relay ->
        val token = relay.signUp()
        val keys = WhspCrypto.generateTopicKeyPair()
        val hook = relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey)
        assertTrue(hook?.startsWith(WhspProtocol.HOOK_PREFIX) == true, hook)
        assertNull(relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey), "held already: no token")
        val url = relay.account.webhookUrl(hook)
        assertEquals(relay.server.http + "/v1/hook/" + hook, url)
        val posted = relay.http.post(url) { setBody(TextContent("""{"title":"Door"}""", ContentType.Application.Json)) }
        assertEquals(202, posted.status.value, posted.bodyAsText())
        val stored = relay.relay.history(keys.topicId).single()
        assertEquals("webhook", WhspCrypto.open(keys.privateKey, keys.topicId, stored.ciphertext).via)
    }

    @Test
    fun `a new token replaces the old and a sealed topic has none`() = withRelay { relay ->
        val token = relay.signUp()
        val keys = WhspCrypto.generateTopicKeyPair()
        val first = relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey) ?: error("a new topic gets a token")
        val second = relay.account.rotateWebhookToken(token, keys.topicId)
        assertTrue(first != second)
        val old = relay.http.post(relay.account.webhookUrl(first)) { setBody(TextContent("Hi", ContentType.Text.Plain)) }
        assertEquals(404, old.status.value)

        val sealed = relay.topic(token)
        val refused = assertFailsWith<ServerRefusal> { relay.account.rotateWebhookToken(token, sealed) }
        assertEquals(ErrorCode.WRONG_TOPIC_KIND, refused.code)
        val other = assertFailsWith<ServerRefusal> { relay.account.registerWebhookTopic(token, sealed, keys.publicKey) }
        assertEquals(ErrorCode.BAD_KEY, other.code)
    }

    @Test
    fun `a post to a webhook url from the client arrives sealed with its title and priority`() = withRelay { relay ->
        val token = relay.signUp()
        val keys = WhspCrypto.generateTopicKeyPair()
        val hook = relay.account.registerWebhookTopic(token, keys.topicId, keys.publicKey) ?: error("a new topic gets a token")
        val posted = relay.relay.publishWebhook(hook, title = "Door", body = "Opened", priority = 4)
        assertEquals(keys.topicId, posted.topicId)
        val opened = WhspCrypto.open(keys.privateKey, keys.topicId, relay.relay.history(keys.topicId).single().ciphertext)
        assertEquals(listOf("Door", "Opened", 4, "webhook"), listOf(opened.title, opened.body, opened.priority, opened.via))
        val gone = assertFailsWith<ServerRefusal> { relay.relay.publishWebhook(relay.account.rotateWebhookToken(token, keys.topicId) + "x", null, "Hi", 3) }
        assertEquals(ErrorCode.UNKNOWN_TOPIC, gone.code)
    }
}
