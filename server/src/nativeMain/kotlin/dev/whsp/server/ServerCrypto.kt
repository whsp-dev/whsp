package dev.whsp.server

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.HMAC
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlin.io.encoding.Base64

/** Server-side hashing and random identifiers. The server never derives or holds any client decryption key. */
internal object ServerCrypto {
    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    private val sha256 by lazy { CryptographyProvider.Default.get(SHA256).hasher() }

    /** Unambiguous alphabet for user codes typed or compared by eye (no 0/O, 1/I/L). */
    private const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun sha256(bytes: ByteArray): ByteArray = sha256.hashBlocking(bytes)

    /** HMAC-SHA256 of [data] under [key]: how Stripe signs its webhooks ([Payments]). */
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray = CryptographyProvider.Default.get(HMAC)
        .keyDecoder(SHA256)
        .decodeFromByteArrayBlocking(HMAC.Key.Format.RAW, key)
        .signatureGenerator()
        .generateSignatureBlocking(data)

    fun randomBytes(size: Int): ByteArray = CryptographyRandom.nextBytes(size)

    fun randomId(bytes: Int = 16): String = b64.encode(randomBytes(bytes))

    /** `XXXX-XXXX` from [CODE_ALPHABET] (~40 bits), shown on the CLI and confirmed in the browser. */
    fun userCode(): String {
        val chars = CharArray(8) { CODE_ALPHABET[CryptographyRandom.nextInt(CODE_ALPHABET.length)] }
        return chars.concatToString(0, 4) + "-" + chars.concatToString(4, 8)
    }

    fun encode(bytes: ByteArray): String = b64.encode(bytes)

    /** Decodes a Base64URL client key that must be exactly [size] bytes, or null when it isn't one. */
    fun decodeKey(encoded: String, size: Int = 32): ByteArray? = runCatching { b64.decode(encoded) }.getOrNull()?.takeIf { it.size == size }

    /** `salt || SHA-256(salt || key)` verifier for a high-entropy client key (already PBKDF2/HKDF-derived client-side). */
    fun verifier(key: ByteArray, salt: ByteArray = randomBytes(16)): Pair<ByteArray, ByteArray> = salt to sha256(salt + key)

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }
}
