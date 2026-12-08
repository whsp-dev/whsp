package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebhookPayloadTest {
    @Test
    fun `a webhook payload seals with via and opens with it`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        val message = WebhookPayload.parse("{\"title\":\"Door\",\"body\":\"Opened\"}".encodeToByteArray(), "application/json", 1L)
        val opened = WhspCrypto.open(keys.privateKey, keys.topicId, WhspCrypto.seal(keys.publicKey, message.payload))
        assertEquals("webhook", opened.via)
        assertEquals(message.payload, opened)
    }

    @Test
    fun `a publish key is valid only when its bytes are a point on the curve`() = runTest {
        assertTrue(WhspCrypto.isValidPublicKey(WhspCrypto.generateTopicKeyPair().publicKey))
        assertFalse(WhspCrypto.isValidPublicKey(offCurveKey()), "65 bytes off the curve")
        assertFalse(WhspCrypto.isValidPublicKey("whsp_pub_short"))
        assertFalse(WhspCrypto.isValidPublicKey("whsp_pub_not*base64"))
        assertFalse(WhspCrypto.isValidPublicKey(WhspCrypto.generateTopicKeyPair().privateKey))
    }

    @Test
    fun `a sealed payload carries no via`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        val sealed = WhspCrypto.seal(keys.publicKey, NotificationPayload(body = "Hi"))
        assertEquals(null, WhspCrypto.open(keys.privateKey, keys.topicId, sealed).via)
    }

    @Test
    fun `a sealed topic writes no kind or token into the vault`() {
        val json = Json { encodeDefaults = true }
        val sealed = json.encodeToString(VaultTopic.serializer(), VaultTopic("t", "n", publicKey = "p", privateKey = "s", createdAtMs = 1))
        assertFalse("kind" in sealed || "webhook_token" in sealed, sealed)
        val hook = VaultTopic("t", "n", publicKey = "p", privateKey = "s", createdAtMs = 1, kind = TopicKind.WEBHOOK, webhookToken = "whsp_hook_x")
        val written = json.encodeToString(VaultTopic.serializer(), hook)
        assertTrue("\"kind\":\"webhook\"" in written && "\"webhook_token\":\"whsp_hook_x\"" in written, written)
        assertEquals(hook, json.decodeFromString(VaultTopic.serializer(), written))
    }
}

/** A `whsp_pub_` key of the right length whose bytes, `0x04` then 64 zeros, are no point on P-256. */
fun offCurveKey(): String = WhspProtocol.PUB_PREFIX + Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(byteArrayOf(4) + ByteArray(64))
