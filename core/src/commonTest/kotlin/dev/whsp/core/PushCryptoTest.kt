package dev.whsp.core

import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotEquals

// The receiving side of a push's encryption (RFC 8291) against the RFC's own example, and what it must refuse.

private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

/** RFC 8291, section 5 and appendix A. */
private object Rfc8291 {
    const val PLAINTEXT = "When I grow up, I want to be a watermelon"
    val keys = PushKeyPair(
        publicKey = base64Url.decode("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4"),
        privateKey = base64Url.decode("q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94"),
        authSecret = base64Url.decode("BTBZMqHH6r4Tts7J_aSIgg"),
    )
    val body = base64Url.decode(
        "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95b" +
            "Qpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN",
    )
}

/**
 * What a sender does (the server's `WebPushCrypto`, which this module can't see): [record] sealed as one `aes128gcm` record for
 * the device whose public key is [publicKey] and auth secret [authSecret]. The test's own, written from RFC 8291 and 8188, and
 * taking the record whole so a test can pad it wrong.
 */
internal suspend fun pushEncrypt(record: ByteArray, publicKey: ByteArray, authSecret: ByteArray): ByteArray {
    val provider = CryptographyProvider.Default
    val ecdh = provider.get(ECDH)
    val hkdf = provider.get(HKDF)
    val sender = ecdh.keyPairGenerator(EC.Curve.P256).generateKey()
    val senderPublic = sender.publicKey.encodeToByteArray(EC.PublicKey.Format.RAW)
    val receiver = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, publicKey)
    val secret = sender.privateKey.sharedSecretGenerator().generateSharedSecretToByteArray(receiver)
    val salt = CryptographyRandom.nextBytes(16)
    suspend fun derive(ikm: ByteArray, salt: ByteArray, info: ByteArray, size: Int) =
        hkdf.secretDerivation(SHA256, size.bytes, salt, info).deriveSecretToByteArray(ikm)
    val ikm = derive(secret, authSecret, "WebPush: info".encodeToByteArray() + byteArrayOf(0) + publicKey + senderPublic, 32)
    val cek = derive(ikm, salt, "Content-Encoding: aes128gcm".encodeToByteArray() + byteArrayOf(0), 16)
    val nonce = derive(ikm, salt, "Content-Encoding: nonce".encodeToByteArray() + byteArrayOf(0), 12)
    val sealed = provider.get(AES.GCM).keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, cek).cipher().encryptWithIv(nonce, record)
    return salt + byteArrayOf(0, 0, 0x10, 0, senderPublic.size.toByte()) + senderPublic + sealed
}

internal suspend fun pushEncrypt(record: ByteArray, keys: PushKeyPair): ByteArray = pushEncrypt(record, keys.publicKey, keys.authSecret)

/** [text] as a sender pads it: the last record's delimiter, then [padding] zeros. */
internal fun pushRecord(text: String, padding: Int = 0): ByteArray = text.encodeToByteArray() + byteArrayOf(2) + ByteArray(padding)

class PushCryptoTest {
    @Test
    fun `rfc 8291's own example opens to its plaintext`() = runTest {
        assertEquals(Rfc8291.PLAINTEXT, PushCrypto.decrypt(Rfc8291.body, Rfc8291.keys).decodeToString())
    }

    @Test
    fun `new keys are a p-256 pair and a secret that a registration carries`() = runTest {
        val keys = PushCrypto.generateKeys()
        assertEquals(65, keys.publicKey.size)
        assertEquals(4, keys.publicKey[0].toInt())
        assertEquals(32, keys.privateKey.size)
        assertEquals(16, keys.authSecret.size)
        assertContentEquals(keys.publicKey, base64Url.decode(keys.registered.p256dh))
        assertContentEquals(keys.authSecret, base64Url.decode(keys.registered.auth))
        assertNotEquals(keys.registered, PushCrypto.generateKeys().registered)
    }

    @Test
    fun `a padded push opens to what was sent whatever the padding`() = runTest {
        val keys = PushCrypto.generateKeys()
        listOf("" to 0, "hi" to 0, "hi" to 1, "{\"message_count\":1}" to 2000).forEach { (text, padding) ->
            assertEquals(text, PushCrypto.decrypt(pushEncrypt(pushRecord(text, padding), keys), keys).decodeToString())
        }
    }

    @Test
    fun `a push for other keys does not open`() = runTest {
        val body = pushEncrypt(pushRecord("hi"), PushCrypto.generateKeys())
        assertFails { PushCrypto.decrypt(body, PushCrypto.generateKeys()) }
    }

    @Test
    fun `a push opened with another auth secret does not open`() = runTest {
        val keys = Rfc8291.keys
        assertFails { PushCrypto.decrypt(Rfc8291.body, PushKeyPair(keys.publicKey, keys.privateKey, ByteArray(16))) }
    }

    @Test
    fun `a push cut short or changed does not open`() = runTest {
        val body = Rfc8291.body
        listOf(0, 16, 85, 86, 102, body.size - 1).forEach { size -> assertFails("cut to $size") { PushCrypto.decrypt(body.copyOf(size), Rfc8291.keys) } }
        // A byte of the salt, of the sender's key, of the ciphertext and of the tag.
        listOf(0, 30, 90, body.size - 1).forEach { at ->
            val changed = body.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
            assertFails("changed at $at") { PushCrypto.decrypt(changed, Rfc8291.keys) }
        }
    }

    @Test
    fun `a push whose padding is wrong does not open`() = runTest {
        val keys = PushCrypto.generateKeys()
        // No delimiter at all, only zeros, and the delimiter of a record that isn't the last.
        val wrong = listOf(byteArrayOf(), ByteArray(8), "hi".encodeToByteArray() + byteArrayOf(1), "hi".encodeToByteArray() + byteArrayOf(1, 0, 0))
        wrong.forEach { record -> assertFails { PushCrypto.decrypt(pushEncrypt(record, keys), keys) } }
    }

    @Test
    fun `a push of more than one record does not open`() = runTest {
        val keys = PushCrypto.generateKeys()
        val body = pushEncrypt(pushRecord("hi", padding = 64), keys)
        // The same body, saying its records are 32 bytes each.
        val smallRecords = body.copyOf().also {
            it[18] = 0
            it[19] = 32
        }
        assertFails { PushCrypto.decrypt(smallRecords, keys) }
    }
}
