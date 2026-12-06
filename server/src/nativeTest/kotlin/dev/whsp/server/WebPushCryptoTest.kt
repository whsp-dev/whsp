package dev.whsp.server

import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.ECDSA
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Web push's message encryption (RFC 8291) against the RFC's own example, and the server's VAPID key (RFC 8292).

private val ecdh = CryptographyProvider.Default.get(ECDH)

/** RFC 8291, section 5 and appendix A. */
private object Rfc8291 {
    val plaintext = "When I grow up, I want to be a watermelon".encodeToByteArray()
    val authSecret = base64Url.decode("BTBZMqHH6r4Tts7J_aSIgg")
    val uaPublic = base64Url.decode("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4")
    val uaPrivate = base64Url.decode("q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94")
    val asPublic = base64Url.decode("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8")
    val asPrivate = base64Url.decode("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw")
    val salt = base64Url.decode("DGv6ra1nlYgDCS1FRnbzlw")
    const val BODY = "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95b" +
        "Qpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN"
}

/**
 * What a browser does with a web push body: opens it with its subscription's private key [uaPrivate] (raw) and secret, and drops the
 * padding. The test's own, written from RFC 8291 and 8188 apart from the server's code.
 */
@OptIn(DelicateCryptographyApi::class)
fun webPushDecrypt(body: ByteArray, uaPrivate: ByteArray, uaPublic: ByteArray, authSecret: ByteArray): ByteArray {
    val salt = body.copyOfRange(0, 16)
    val idLength = body[20].toInt()
    val asPublic = body.copyOfRange(21, 21 + idLength)
    val sealed = body.copyOfRange(21 + idLength, body.size)
    val private = ecdh.privateKeyDecoder(EC.Curve.P256).decodeFromByteArrayBlocking(EC.PrivateKey.Format.RAW, uaPrivate)
    val sender = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArrayBlocking(EC.PublicKey.Format.RAW, asPublic)
    val secret = private.sharedSecretGenerator().generateSharedSecretToByteArrayBlocking(sender)
    val hkdf = CryptographyProvider.Default.get(HKDF)
    fun derive(ikm: ByteArray, salt: ByteArray, info: ByteArray, size: Int) =
        hkdf.secretDerivation(SHA256, size.bytes, salt, info).deriveSecretToByteArrayBlocking(ikm)
    val ikm = derive(secret, authSecret, "WebPush: info".encodeToByteArray() + byteArrayOf(0) + uaPublic + asPublic, 32)
    val cek = derive(ikm, salt, "Content-Encoding: aes128gcm".encodeToByteArray() + byteArrayOf(0), 16)
    val nonce = derive(ikm, salt, "Content-Encoding: nonce".encodeToByteArray() + byteArrayOf(0), 12)
    val key = CryptographyProvider.Default.get(AES.GCM).keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, cek)
    val record = key.cipher().decryptWithIvBlocking(nonce, sealed)
    val delimiter = record.indexOfLast { it != 0.toByte() }
    assertEquals(2, record[delimiter].toInt(), "a single record ends with the last-record delimiter")
    return record.copyOfRange(0, delimiter)
}

class WebPushCryptoTest {
    @Test
    fun `a message encrypts to rfc 8291's own example`() {
        val asPrivate = ecdh.privateKeyDecoder(EC.Curve.P256).decodeFromByteArrayBlocking(EC.PrivateKey.Format.RAW, Rfc8291.asPrivate)
        val body = WebPushCrypto.encrypt(
            Rfc8291.plaintext,
            Rfc8291.uaPublic,
            Rfc8291.authSecret,
            salt = Rfc8291.salt,
            asPrivate = asPrivate,
            asPublic = Rfc8291.asPublic,
        )
        assertEquals(Rfc8291.BODY, base64Url.encode(body))
    }

    @Test
    fun `a padded message is always the same length and opens to itself`() {
        val bodies = listOf("", "hi", "x".repeat(WebPushCrypto.maxPlaintext(WebPushSender.BODY_BYTES))).map { text ->
            val body = WebPushCrypto.encrypt(text.encodeToByteArray(), Rfc8291.uaPublic, Rfc8291.authSecret, WebPushSender.BODY_BYTES)
            assertEquals(text, webPushDecrypt(body, Rfc8291.uaPrivate, Rfc8291.uaPublic, Rfc8291.authSecret).decodeToString())
            body
        }
        assertEquals(setOf(WebPushSender.BODY_BYTES), bodies.map { it.size }.toSet())
        assertTrue(bodies[0].copyOfRange(0, 16).contentEquals(bodies[1].copyOfRange(0, 16)).not(), "each message has its own salt")
        assertFailsWith<IllegalArgumentException> {
            WebPushCrypto.encrypt(
                ByteArray(WebPushCrypto.maxPlaintext(WebPushSender.BODY_BYTES) + 1),
                Rfc8291.uaPublic,
                Rfc8291.authSecret,
                WebPushSender.BODY_BYTES,
            )
        }
    }

    @Test
    fun `only a point on the curve is a subscription's key`() {
        assertTrue(WebPushCrypto.isPublicKey(Rfc8291.uaPublic))
        assertFalse(WebPushCrypto.isPublicKey(Rfc8291.uaPublic.copyOf().also { it[64] = (it[64] + 1).toByte() }))
        assertFalse(WebPushCrypto.isPublicKey(ByteArray(65).also { it[0] = 4 }))
        assertFalse(WebPushCrypto.isPublicKey(Rfc8291.uaPublic.copyOf(33)))
    }

    @Test
    fun `the vapid key is made once and signs a jwt its public key verifies`() {
        val database = WhspDatabase.inMemory()
        try {
            val vapid = VapidKey.load(database, MutableClock())
            assertEquals(vapid.publicKeyBase64, VapidKey.load(database).publicKeyBase64)
            assertEquals(65, vapid.publicKey.size)

            val header = vapid.authorization("https://fcm.googleapis.com/fcm/send/abc", "mailto:ops@example.com", 1_000_000_000_000)
            val (token, key) = checkNotNull(Regex("^vapid t=([^,]+), k=(.+)$").find(header)).destructured
            assertEquals(vapid.publicKeyBase64, key)
            val (head, claims, signature) = token.split('.')
            assertEquals("""{"typ":"JWT","alg":"ES256"}""", base64Url.decode(head).decodeToString())
            assertEquals(
                """{"aud":"https://fcm.googleapis.com","exp":1000043200,"sub":"mailto:ops@example.com"}""",
                base64Url.decode(claims).decodeToString(),
            )
            val verifier = CryptographyProvider.Default.get(ECDSA).publicKeyDecoder(EC.Curve.P256)
                .decodeFromByteArrayBlocking(EC.PublicKey.Format.RAW, vapid.publicKey)
                .signatureVerifier(SHA256, ECDSA.SignatureFormat.RAW)
            assertTrue(verifier.tryVerifySignatureBlocking("$head.$claims".encodeToByteArray(), base64Url.decode(signature)))
        } finally {
            database.close()
        }
    }

    @Test
    fun `the jwt's audience is the endpoint's origin with a port only when it isn't the default`() {
        val database = WhspDatabase.inMemory()
        try {
            val vapid = VapidKey.load(database)
            fun audience(endpoint: String): String {
                val token = vapid.authorization(endpoint, "https://example.com", 0).substringAfter("t=").substringBefore(",")
                val claims = base64Url.decode(token.split('.')[1]).decodeToString()
                return claims.substringAfter("\"aud\":\"").substringBefore('"')
            }
            assertEquals("https://updates.push.services.mozilla.com", audience("https://updates.push.services.mozilla.com:443/wpush/v2/x"))
            assertEquals("https://web.push.apple.com:8443", audience("https://web.push.apple.com:8443/x"))
        } finally {
            database.close()
        }
    }
}
