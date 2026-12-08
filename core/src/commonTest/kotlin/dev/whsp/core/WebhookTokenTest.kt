package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WebhookTokenTest {
    @Test
    fun `a new webhook token is the prefix and 32 random bytes`() {
        val token = WhspCrypto.newWebhookToken()
        assertTrue(token.startsWith(WhspProtocol.HOOK_PREFIX))
        assertTrue(WhspCrypto.isValidWebhookToken(token))
        assertNotEquals(token, WhspCrypto.newWebhookToken())
    }

    @Test
    fun `a token in any other shape is refused`() {
        val good = "whsp_hook_AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        assertTrue(WhspCrypto.isValidWebhookToken(good))
        listOf(
            "",
            "whsp_hook_",
            good.removePrefix(WhspProtocol.HOOK_PREFIX),
            "whsp_tok_" + good.removePrefix(WhspProtocol.HOOK_PREFIX),
            good.dropLast(1),
            good + "A",
            // Base64 that isn't URL-safe, and padding.
            good.dropLast(1) + "+",
            good.dropLast(1) + "=",
            // A last character whose two spare bits aren't zero, which no 32 bytes encode to.
            good.dropLast(1) + "9",
        ).forEach { assertFalse(WhspCrypto.isValidWebhookToken(it), it) }
    }

    @Test
    fun `the hash of a token is base64url sha-256 of its text`() = runTest {
        // The pair docs/PROTOCOL.md §1 gives, so the web can check its own against it.
        assertEquals(
            "_3Ud1-gUaIjiIb6hl3rYTrRB1ePPzFmRcsOgR0aCXeE",
            WhspCrypto.webhookTokenHash("whsp_hook_AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"),
        )
    }
}
