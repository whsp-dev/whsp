package dev.whsp.core

import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64

/**
 * Stateless v1 E2EE sealed-box cryptography using ECDH P-256 + HKDF-SHA256 + AES-256-GCM.
 *
 * Publishers only need the `whsp_pub_...` key to seal payloads; the relay never sees plaintext,
 * encryption keys, or human-readable topic names.
 */
object WhspCrypto {
    private const val TOPIC_DOMAIN = "whsp-topic-v1:"
    private const val AAD_PREFIX = "whsp-v1:"
    private const val TOPIC_ID_BYTES = 16
    private const val AES_KEY_BYTES = 32
    private const val SEC_FORMAT_VERSION: Byte = 1
    private const val WEBHOOK_TOKEN_CHARS = 43

    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val provider: CryptographyProvider by lazy { CryptographyProvider.Default }
    private val ecdh by lazy { provider.get(ECDH) }
    private val hkdf by lazy { provider.get(HKDF) }
    private val aesGcm by lazy { provider.get(AES.GCM) }
    private val sha256 by lazy { provider.get(SHA256) }

    /** Validates safe URL-safe `topicId` tokens accepted by the relay routes. */
    fun isValidTopicId(topicId: String): Boolean = topicId.length in 16..64 && topicId.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    /** Generates a new P-256 topic keypair and its deterministic `topicId`. */
    suspend fun generateTopicKeyPair(): TopicKeyPair {
        val pair = ecdh.keyPairGenerator(EC.Curve.P256).generateKey()
        val rawPub = pair.publicKey.encodeToByteArray(EC.PublicKey.Format.RAW)
        val privBytes = pair.privateKey.encodeToByteArray(EC.PrivateKey.Format.RAW)
        require(rawPub.size == 65) { "Expected 65-byte uncompressed P-256 public key, got ${rawPub.size}" }
        require(privBytes.size == 32) { "Expected 32-byte raw P-256 private scalar, got ${privBytes.size}" }
        val topicId = deriveTopicId(rawPub)
        val pubStr = WhspProtocol.PUB_PREFIX + b64.encode(rawPub)
        val secBytes = packSecretBlob(rawPub, privBytes)
        val secStr = WhspProtocol.SEC_PREFIX + b64.encode(secBytes)
        return TopicKeyPair(
            topicId = topicId,
            publicKey = pubStr,
            privateKey = secStr,
        )
    }

    /** Derives the opaque server-facing `topicId` from a `whsp_pub_...` public key. */
    suspend fun deriveTopicIdFromPublic(publicKey: String): String = deriveTopicId(decodePublicKeyBytes(publicKey))

    /** Derives the opaque server-facing `topicId` directly from a `whsp_sec_...` secret key. */
    suspend fun deriveTopicIdFromSecret(privateKey: String): String = deriveTopicId(unpackSecretBlob(privateKey).first)

    /** Extracts the matching `whsp_pub_...` key string from a `whsp_sec_...` secret key. */
    fun derivePublicKeyFromSecret(privateKey: String): String = WhspProtocol.PUB_PREFIX + b64.encode(unpackSecretBlob(privateKey).first)

    /**
     * Whether [publicKey] is a `whsp_pub_` key whose 65 bytes are a point on P-256, so [seal] can seal to it. [deriveTopicIdFromPublic]
     * only hashes the bytes, so it takes any 65; a server that will seal to a key it was given checks it with this first.
     */
    suspend fun isValidPublicKey(publicKey: String): Boolean {
        val raw = try {
            decodePublicKeyBytes(publicKey)
        } catch (_: IllegalArgumentException) {
            return false
        }
        // Not only decoded: some providers (the JDK's) take bytes off the curve until a key agreement uses them, as sealing does.
        return try {
            val point = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, raw)
            ecdh.keyPairGenerator(EC.Curve.P256).generateKey().privateKey.sharedSecretGenerator().generateSharedSecretToByteArray(point)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Each provider (OpenSSL, Apple's, the JDK's) throws its own type for bytes that aren't a point on the curve.
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            false
        }
    }

    /**
     * A new webhook token (docs/PROTOCOL.md §1): [WhspProtocol.HOOK_PREFIX] and Base64URL of [WhspProtocol.WEBHOOK_TOKEN_BYTES] random
     * bytes. The client makes it and keeps it in the vault before the server hears of it, so a failed call never loses a URL.
     */
    fun newWebhookToken(): String = WhspProtocol.HOOK_PREFIX + b64.encode(CryptographyRandom.nextBytes(WhspProtocol.WEBHOOK_TOKEN_BYTES))

    /** Whether [token] is a webhook token as [newWebhookToken] makes them: the prefix, then exactly 32 bytes in Base64URL. */
    fun isValidWebhookToken(token: String): Boolean {
        val encoded = token.removePrefix(WhspProtocol.HOOK_PREFIX)
        if (encoded.length == token.length || encoded.length != WEBHOOK_TOKEN_CHARS) return false
        // Decoding refuses anything outside Base64URL; encoding again refuses a last character with stray bits, so each token has
        // one spelling.
        return try {
            b64.encode(b64.decode(encoded)) == encoded
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /**
     * What the server keeps of a webhook token, and shows the account in its topic list: Base64URL (no padding) of SHA-256 of
     * [token]'s UTF-8 bytes. A client compares it with its vault's token to find one the server never heard of.
     */
    suspend fun webhookTokenHash(token: String): String = b64.encode(sha256.hasher().hash(token.encodeToByteArray()))

    /** Encrypts [payload] into a Base64URL sealed envelope for holders of [publicKey]. */
    suspend fun seal(publicKey: String, payload: NotificationPayload): String = sealText(publicKey, json.encodeToString(payload))

    /** Seals [plaintext] as [seal] seals a payload's JSON: only for the vector test's payload with fields no client knows. */
    internal suspend fun sealText(publicKey: String, plaintext: String): String {
        val recipientRawPub = decodePublicKeyBytes(publicKey)
        val recipientPub = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, recipientRawPub)
        val topicId = deriveTopicId(recipientRawPub)

        val ephPair = ecdh.keyPairGenerator(EC.Curve.P256).generateKey()
        val ephRawPub = ephPair.publicKey.encodeToByteArray(EC.PublicKey.Format.RAW)
        val sharedSecret = ephPair.privateKey.sharedSecretGenerator().generateSharedSecretToByteArray(recipientPub)

        val keyBytes = deriveAesKey(sharedSecret, recipientRawPub, topicId, ephRawPub)
        val aesKey = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, keyBytes)
        val aad = "$AAD_PREFIX$topicId".encodeToByteArray()
        val gcmBytes = aesKey.cipher().encrypt(plaintext.encodeToByteArray(), associatedData = aad)

        val out = ByteArray(1 + 2 + ephRawPub.size + gcmBytes.size)
        out[0] = WhspProtocol.VERSION.toByte()
        writeU16(out, 1, ephRawPub.size)
        ephRawPub.copyInto(out, destinationOffset = 3)
        gcmBytes.copyInto(out, destinationOffset = 3 + ephRawPub.size)
        return b64.encode(out)
    }

    /** Decrypts and authenticates [ciphertext] using [privateKey] bound to [topicId]. */
    suspend fun open(privateKey: String, topicId: String, ciphertext: String): NotificationPayload {
        val (recipientRawPub, recipientPrivBytes) = unpackSecretBlob(privateKey)
        val expectedTopicId = deriveTopicId(recipientRawPub)
        require(topicId == expectedTopicId) { "Topic ID mismatch: expected $expectedTopicId, got $topicId" }

        val raw = b64.decode(ciphertext)
        require(raw.size >= 4) { "Ciphertext envelope too short" }
        require(raw[0].toInt() == WhspProtocol.VERSION) { "Unsupported envelope version: ${raw[0].toInt()}" }

        val ephLen = readU16(raw, 1)
        require(ephLen in 32..256 && 3 + ephLen < raw.size) { "Invalid ephemeral public key length: $ephLen" }

        val ephRawPub = raw.copyOfRange(3, 3 + ephLen)
        val gcmBytes = raw.copyOfRange(3 + ephLen, raw.size)

        val ephPub = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, ephRawPub)
        val privKey = decodePrivateKey(recipientPrivBytes)
        val sharedSecret = privKey.sharedSecretGenerator().generateSharedSecretToByteArray(ephPub)

        val keyBytes = deriveAesKey(sharedSecret, recipientRawPub, topicId, ephRawPub)
        val aesKey = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, keyBytes)
        val aad = "$AAD_PREFIX$topicId".encodeToByteArray()
        val plaintext = aesKey.cipher().decrypt(gcmBytes, associatedData = aad)
        return json.decodeFromString<NotificationPayload>(plaintext.decodeToString())
    }

    private suspend fun deriveTopicId(rawPubKey: ByteArray): String {
        val input = TOPIC_DOMAIN.encodeToByteArray() + rawPubKey
        val digest = sha256.hasher().hash(input)
        return b64.encode(digest.copyOfRange(0, TOPIC_ID_BYTES))
    }

    private suspend fun deriveAesKey(sharedSecret: ByteArray, recipientRawPub: ByteArray, topicId: String, ephRawPub: ByteArray): ByteArray {
        val info = "$AAD_PREFIX$topicId:".encodeToByteArray() + ephRawPub
        return hkdf.secretDerivation(
            digest = SHA256,
            outputSize = AES_KEY_BYTES.bytes,
            salt = recipientRawPub,
            info = info,
        ).deriveSecretToByteArray(sharedSecret)
    }

    private suspend fun decodePrivateKey(bytes: ByteArray): ECDH.PrivateKey {
        val format = if (bytes.size == 32) EC.PrivateKey.Format.RAW else EC.PrivateKey.Format.DER
        return ecdh.privateKeyDecoder(EC.Curve.P256).decodeFromByteArray(format, bytes)
    }

    private fun decodePublicKeyBytes(publicKey: String): ByteArray {
        require(publicKey.startsWith(WhspProtocol.PUB_PREFIX)) { "Public key must start with ${WhspProtocol.PUB_PREFIX}" }
        val bytes = b64.decode(publicKey.removePrefix(WhspProtocol.PUB_PREFIX))
        require(bytes.size == 65) { "Invalid P-256 raw public key length: ${bytes.size}" }
        return bytes
    }

    private fun packSecretBlob(rawPub: ByteArray, privBytes: ByteArray): ByteArray = packKeyPairBytes(rawPub, privBytes)

    /**
     * Packs a raw P-256 keypair as `[ver=1][u16 pubLen][rawPub][u16 privLen][rawPriv]` (102 B for P-256).
     * Shared by `whsp_sec_...` topic keys and `whsp_pair_sec_...` pairing keys so no client ever has to
     * derive a public key from a private scalar (unsupported on the JDK provider without BouncyCastle).
     */
    internal fun packKeyPairBytes(rawPub: ByteArray, privBytes: ByteArray): ByteArray {
        val out = ByteArray(1 + 2 + rawPub.size + 2 + privBytes.size)
        out[0] = SEC_FORMAT_VERSION
        writeU16(out, 1, rawPub.size)
        rawPub.copyInto(out, destinationOffset = 3)
        val privLenOff = 3 + rawPub.size
        writeU16(out, privLenOff, privBytes.size)
        privBytes.copyInto(out, destinationOffset = privLenOff + 2)
        return out
    }

    private fun unpackSecretBlob(privateKey: String): Pair<ByteArray, ByteArray> {
        require(privateKey.startsWith(WhspProtocol.SEC_PREFIX)) { "Secret key must start with ${WhspProtocol.SEC_PREFIX}" }
        return unpackKeyPairBytes(b64.decode(privateKey.removePrefix(WhspProtocol.SEC_PREFIX)))
    }

    /** Inverse of [packKeyPairBytes]: returns `(rawPub, rawPriv)`. */
    internal fun unpackKeyPairBytes(raw: ByteArray): Pair<ByteArray, ByteArray> {
        require(raw.size >= 5 && raw[0] == SEC_FORMAT_VERSION) { "Unsupported secret key format" }
        val pubLen = readU16(raw, 1)
        val privLenOff = 3 + pubLen
        require(privLenOff + 2 <= raw.size) { "Corrupt secret key blob" }
        val privLen = readU16(raw, privLenOff)
        val end = privLenOff + 2 + privLen
        require(end == raw.size) { "Corrupt secret key length" }
        return raw.copyOfRange(3, privLenOff) to raw.copyOfRange(privLenOff + 2, end)
    }

    private fun writeU16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun readU16(buf: ByteArray, offset: Int): Int = ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
}
