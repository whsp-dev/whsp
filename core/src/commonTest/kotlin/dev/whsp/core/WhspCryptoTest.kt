package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WhspCryptoTest {
    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    @Test
    fun `keygen gives prefixed keys and a topic id derived from the public key`() = runTest {
        val kp = WhspCrypto.generateTopicKeyPair()
        assertTrue(kp.publicKey.startsWith(WhspProtocol.PUB_PREFIX))
        assertTrue(kp.privateKey.startsWith(WhspProtocol.SEC_PREFIX))
        assertTrue(WhspCrypto.isValidTopicId(kp.topicId))
        assertEquals(kp.topicId, WhspCrypto.deriveTopicIdFromPublic(kp.publicKey))
        assertEquals(kp.topicId, WhspCrypto.deriveTopicIdFromSecret(kp.privateKey))
        assertEquals(kp.publicKey, WhspCrypto.derivePublicKeyFromSecret(kp.privateKey))
    }

    @Test
    fun `a sealed payload opens unchanged`() = runTest {
        val kp = WhspCrypto.generateTopicKeyPair()
        val payload = NotificationPayload(
            title = "Disk Alert",
            body = "Root filesystem at 94%",
            priority = 5,
            tags = listOf("ops", "warning"),
            clickUrl = "https://whsp.dev/incidents/42",
            sentAtMs = 1_796_472_000_000L,
        )

        val sealed = WhspCrypto.seal(kp.publicKey, payload)
        assertTrue(!sealed.contains("Disk Alert"))
        assertTrue(!sealed.contains("94%"))

        val opened = WhspCrypto.open(kp.privateKey, kp.topicId, sealed)
        assertEquals(payload, opened)
    }

    @Test
    fun `each seal uses a fresh ephemeral key so ciphertexts differ`() = runTest {
        val kp = WhspCrypto.generateTopicKeyPair()
        val payload = NotificationPayload(body = "Identical message")

        val c1 = WhspCrypto.seal(kp.publicKey, payload)
        val c2 = WhspCrypto.seal(kp.publicKey, payload)
        assertNotEquals(c1, c2)
        assertEquals(payload, WhspCrypto.open(kp.privateKey, kp.topicId, c1))
        assertEquals(payload, WhspCrypto.open(kp.privateKey, kp.topicId, c2))
    }

    @Test
    fun `another topic secret key cannot open a message`() = runTest {
        val recipient = WhspCrypto.generateTopicKeyPair()
        val attacker = WhspCrypto.generateTopicKeyPair()
        val sealed = WhspCrypto.seal(recipient.publicKey, NotificationPayload(body = "Secret"))

        assertFails {
            WhspCrypto.open(attacker.privateKey, recipient.topicId, sealed)
        }
    }

    @Test
    fun `a tampered ciphertext fails authentication`() = runTest {
        val kp = WhspCrypto.generateTopicKeyPair()
        val sealed = WhspCrypto.seal(kp.publicKey, NotificationPayload(body = "Integrity check"))
        val raw = b64.decode(sealed)
        raw[raw.lastIndex] = (raw[raw.lastIndex].toInt() xor 0xFF).toByte()
        val tampered = b64.encode(raw)

        assertFails {
            WhspCrypto.open(kp.privateKey, kp.topicId, tampered)
        }
    }

    @Test
    fun `a message bound to one topic id does not open under another`() = runTest {
        val kp1 = WhspCrypto.generateTopicKeyPair()
        val kp2 = WhspCrypto.generateTopicKeyPair()
        val sealed = WhspCrypto.seal(kp1.publicKey, NotificationPayload(body = "Bound to topic 1"))

        assertFails {
            WhspCrypto.open(kp1.privateKey, kp2.topicId, sealed)
        }
    }
}
