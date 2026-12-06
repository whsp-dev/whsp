package dev.whsp.core

import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlin.io.encoding.Base64

/**
 * The keys a device's pushes are encrypted for (RFC 8291), all raw: its P-256 [publicKey] (65 bytes, uncompressed) and
 * [authSecret] (16 bytes), which the server gets as [registered], and the [privateKey] (32 bytes), which never leaves the device.
 */
class PushKeyPair(val publicKey: ByteArray, val privateKey: ByteArray, val authSecret: ByteArray) {
    init {
        require(publicKey.size == PushCrypto.PUBLIC_KEY_BYTES && privateKey.size == PushCrypto.PRIVATE_KEY_BYTES) { "Not a raw P-256 key pair" }
        require(authSecret.size == PushCrypto.AUTH_BYTES) { "A push's auth secret is ${PushCrypto.AUTH_BYTES} bytes" }
    }

    /** The public half as a device registration carries it (docs/PROTOCOL.md §4, Devices). */
    val registered: WebPushKeys get() = WebPushKeys(PushCrypto.base64Url.encode(publicKey), PushCrypto.base64Url.encode(authSecret))
}

/**
 * The receiving side of a push's encryption (RFC 8291, `aes128gcm` from RFC 8188), for a device that holds its own push keys: an
 * iPhone, whose pushes the server encrypts as it does a browser's (docs/PROTOCOL.md §4, Push). The sender's ephemeral P-256 key
 * agrees a secret with the device's, the device's auth secret goes into the key, and the message is one AES-128-GCM record, padded.
 */
object PushCrypto {
    const val PUBLIC_KEY_BYTES = 65
    const val PRIVATE_KEY_BYTES = 32
    const val AUTH_BYTES = 16
    private const val SALT_BYTES = 16
    private const val RECORD_SIZE_BYTES = 4
    private const val HEADER_BYTES = SALT_BYTES + RECORD_SIZE_BYTES + 1 + PUBLIC_KEY_BYTES
    private const val TAG_BYTES = 16
    private const val KEY_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val IKM_BYTES = 32
    private const val LAST_RECORD: Byte = 2
    private const val BYTE_MASK = 0xFF

    internal val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    private val provider: CryptographyProvider by lazy { CryptographyProvider.Default }
    private val ecdh by lazy { provider.get(ECDH) }
    private val hkdf by lazy { provider.get(HKDF) }
    private val aesGcm by lazy { provider.get(AES.GCM) }

    /** New push keys for this install: a P-256 key pair and a random auth secret. */
    suspend fun generateKeys(): PushKeyPair {
        val pair = ecdh.keyPairGenerator(EC.Curve.P256).generateKey()
        return PushKeyPair(
            pair.publicKey.encodeToByteArray(EC.PublicKey.Format.RAW),
            pair.privateKey.encodeToByteArray(EC.PrivateKey.Format.RAW),
            CryptographyRandom.nextBytes(AUTH_BYTES),
        )
    }

    /**
     * Opens [body], an `aes128gcm` push of one record encrypted for [keys], and gives what it carried without its padding. Throws
     * when it isn't one: cut short, made for other keys, changed on the way, or padded wrong.
     */
    suspend fun decrypt(body: ByteArray, keys: PushKeyPair): ByteArray {
        require(body.size >= HEADER_BYTES + 1 + TAG_BYTES) { "A push body is at least ${HEADER_BYTES + 1 + TAG_BYTES} bytes" }
        val salt = body.copyOfRange(0, SALT_BYTES)
        val recordSize = uint32(body, SALT_BYTES)
        require(body[SALT_BYTES + RECORD_SIZE_BYTES].toInt() == PUBLIC_KEY_BYTES) { "A push body's key id is the sender's public key" }
        val senderPublic = body.copyOfRange(HEADER_BYTES - PUBLIC_KEY_BYTES, HEADER_BYTES)
        val sealed = body.copyOfRange(HEADER_BYTES, body.size)
        // One record, the last: more than a record's worth would be several, which a push never is.
        require(sealed.size <= recordSize) { "A push body is one record" }

        val private = ecdh.privateKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PrivateKey.Format.RAW, keys.privateKey)
        val sender = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, senderPublic)
        val ecdhSecret = private.sharedSecretGenerator().generateSharedSecretToByteArray(sender)

        val keyInfo = "WebPush: info".encodeToByteArray() + 0 + keys.publicKey + senderPublic
        val ikm = derive(ecdhSecret, keys.authSecret, keyInfo, IKM_BYTES)
        val cek = derive(ikm, salt, "Content-Encoding: aes128gcm".encodeToByteArray() + 0, KEY_BYTES)
        val nonce = derive(ikm, salt, "Content-Encoding: nonce".encodeToByteArray() + 0, NONCE_BYTES)

        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, cek)
        // RFC 8291 derives the nonce with the key; the sender made both new for this message.
        val record = key.cipher().decryptWithIv(nonce, sealed)
        // What was sent, the delimiter of a last record, then zeros.
        val delimiter = record.indexOfLast { it != 0.toByte() }
        require(delimiter >= 0 && record[delimiter] == LAST_RECORD) { "A push body's record ends with the last record's delimiter" }
        return record.copyOfRange(0, delimiter)
    }

    private suspend fun derive(ikm: ByteArray, salt: ByteArray, info: ByteArray, size: Int): ByteArray =
        hkdf.secretDerivation(digest = SHA256, outputSize = size.bytes, salt = salt, info = info).deriveSecretToByteArray(ikm)

    private fun uint32(bytes: ByteArray, offset: Int): Long = (0 until RECORD_SIZE_BYTES).fold(0L) { value, i ->
        (value shl 8) or
            (bytes[offset + i].toLong() and BYTE_MASK.toLong())
    }

    private operator fun ByteArray.plus(byte: Int): ByteArray = this + byte.toByte()
}
