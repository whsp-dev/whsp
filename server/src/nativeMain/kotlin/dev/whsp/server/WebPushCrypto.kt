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
import dev.whyoleg.cryptography.operations.SignatureGenerator
import dev.whyoleg.cryptography.random.CryptographyRandom
import io.ktor.http.Url
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64

/** Base64URL without padding: how web push writes keys, and how a JWT writes each part. */
internal val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

/**
 * A JWT signed ES256: [header] and [claims] (each a JSON object) as Base64URL, and [signer]'s signature over both, which must be
 * the raw `r || s` a JWT takes. The server signs two kinds: a web push's (VAPID) and APNs's provider token.
 */
internal fun es256Jwt(header: String, claims: String, signer: SignatureGenerator): String {
    val signingInput = "${base64Url.encode(header.encodeToByteArray())}.${base64Url.encode(claims.encodeToByteArray())}"
    return "$signingInput.${base64Url.encode(signer.generateSignatureBlocking(signingInput.encodeToByteArray()))}"
}

/**
 * The message encryption of web push (RFC 8291, `aes128gcm` from RFC 8188), which only the browser that subscribed can open: an
 * ephemeral P-256 key agrees a secret with the subscription's public key (`p256dh`), its `auth` secret goes into the key, and the
 * message is one AES-128-GCM record. The browser decrypts it itself, before the service worker sees it. A push to an iPhone is
 * encrypted the same way for the keys the app registered ([ApnsSender]), and its notification extension decrypts it.
 */
object WebPushCrypto {
    const val SALT_BYTES = 16
    const val AUTH_BYTES = 16
    const val PUBLIC_KEY_BYTES = 65
    private const val RECORD_SIZE = 4096
    private const val HEADER_BYTES = SALT_BYTES + 4 + 1 + PUBLIC_KEY_BYTES
    private const val TAG_BYTES = 16
    private const val KEY_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val IKM_BYTES = 32
    private const val LAST_RECORD: Byte = 2
    private const val BYTE_MASK = 0xFF

    private val provider = CryptographyProvider.Default
    private val ecdh by lazy { provider.get(ECDH) }
    private val hkdf by lazy { provider.get(HKDF) }
    private val aesGcm by lazy { provider.get(AES.GCM) }

    /** The most plaintext a body of [bodyBytes] carries: its header, the record's delimiter and its tag take the rest. */
    fun maxPlaintext(bodyBytes: Int): Int = bodyBytes - HEADER_BYTES - 1 - TAG_BYTES

    /**
     * Encrypts [plaintext] for the subscription with public key [uaPublic] (65 bytes, uncompressed) and secret [authSecret], padded
     * so the body is [bodyBytes] long whatever the plaintext (null: no padding). [salt] and the sender's key pair ([asPrivate] and
     * [asPublic], raw) are fresh for each message; tests pass RFC 8291's own.
     */
    fun encrypt(
        plaintext: ByteArray,
        uaPublic: ByteArray,
        authSecret: ByteArray,
        bodyBytes: Int? = null,
        salt: ByteArray = CryptographyRandom.nextBytes(SALT_BYTES),
        asPrivate: ECDH.PrivateKey? = null,
        asPublic: ByteArray? = null,
    ): ByteArray {
        require(uaPublic.size == PUBLIC_KEY_BYTES && authSecret.size == AUTH_BYTES && salt.size == SALT_BYTES)
        val padding = bodyBytes?.let { maxPlaintext(it) - plaintext.size } ?: 0
        require(padding >= 0) { "A web push holds at most ${bodyBytes?.let(::maxPlaintext)} bytes" }
        val (privateKey, publicKey) = if (asPrivate != null && asPublic != null) {
            asPrivate to asPublic
        } else {
            val pair = ecdh.keyPairGenerator(EC.Curve.P256).generateKeyBlocking()
            pair.privateKey to pair.publicKey.encodeToByteArrayBlocking(EC.PublicKey.Format.RAW)
        }
        val ua = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArrayBlocking(EC.PublicKey.Format.RAW, uaPublic)
        val ecdhSecret = privateKey.sharedSecretGenerator().generateSharedSecretToByteArrayBlocking(ua)

        val keyInfo = "WebPush: info".encodeToByteArray() + 0 + uaPublic + publicKey
        val ikm = derive(ecdhSecret, authSecret, keyInfo, IKM_BYTES)
        val cek = derive(ikm, salt, "Content-Encoding: aes128gcm".encodeToByteArray() + 0, KEY_BYTES)
        val nonce = derive(ikm, salt, "Content-Encoding: nonce".encodeToByteArray() + 0, NONCE_BYTES)

        val record = plaintext + LAST_RECORD + ByteArray(padding)
        val key = aesGcm.keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, cek)

        // RFC 8291 derives the nonce with the key, and both are new for each message (a fresh salt and ECDH key), so it never repeats.
        @OptIn(DelicateCryptographyApi::class)
        val sealed = key.cipher().encryptWithIvBlocking(nonce, record)

        val header = salt + uint32(RECORD_SIZE) + PUBLIC_KEY_BYTES.toByte() + publicKey
        return header + sealed
    }

    /** True when [p256dh] is a P-256 point a browser could have made, raw and uncompressed. */
    fun isPublicKey(p256dh: ByteArray): Boolean = p256dh.size == PUBLIC_KEY_BYTES && try {
        ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArrayBlocking(EC.PublicKey.Format.RAW, p256dh)
        true
    } catch (
        // Each provider (CryptoKit, OpenSSL) throws its own type for a point not on the curve.
        @Suppress("TooGenericExceptionCaught") _: Exception,
    ) {
        false
    }

    private fun derive(ikm: ByteArray, salt: ByteArray, info: ByteArray, size: Int): ByteArray =
        hkdf.secretDerivation(digest = SHA256, outputSize = size.bytes, salt = salt, info = info).deriveSecretToByteArrayBlocking(ikm)

    private fun uint32(value: Int) = ByteArray(4) { (value ushr (8 * (3 - it)) and BYTE_MASK).toByte() }

    private operator fun ByteArray.plus(byte: Int): ByteArray = this + byte.toByte()
}

/**
 * The server's own key for web push (VAPID, RFC 8292): browsers subscribe with its public half ([publicKey], raw, 65 bytes), and each
 * push carries a JWT signed with it, so a push service takes pushes for those subscriptions only from this server. Kept in the
 * database ([load]), made there on first start.
 */
class VapidKey(private val privateKeyRaw: ByteArray, val publicKey: ByteArray) {
    private val signer = CryptographyProvider.Default.get(ECDSA).privateKeyDecoder(EC.Curve.P256)
        .decodeFromByteArrayBlocking(EC.PrivateKey.Format.RAW, privateKeyRaw)
        .signatureGenerator(SHA256, ECDSA.SignatureFormat.RAW)

    /** The public key as the browser's `applicationServerKey` and the `k` of the `Authorization` header take it. */
    val publicKeyBase64: String = base64Url.encode(publicKey)

    override fun toString(): String = "VapidKey($publicKeyBase64)"

    /**
     * The `Authorization` header for a push to [endpoint]: a JWT (ES256) for the endpoint's origin, valid for 12 hours from [nowMs],
     * naming [contact] (a `mailto:` or `https:` URL the push service may write to), and the public key.
     */
    fun authorization(endpoint: String, contact: String, nowMs: Long): String {
        val url = Url(endpoint)
        val port = if (url.specifiedPort == 0 || url.specifiedPort == url.protocol.defaultPort) "" else ":${url.specifiedPort}"
        val audience = "${url.protocol.name}://${url.host}$port"
        val claims = buildJsonObject {
            put("aud", audience)
            put("exp", nowMs / MS_PER_SECOND + LIFETIME_SECONDS)
            put("sub", contact)
        }
        return "vapid t=${es256Jwt(VAPID_HEADER, claims.toString(), signer)}, k=$publicKeyBase64"
    }

    companion object {
        private const val NAME = "vapid"
        private const val VAPID_HEADER = """{"typ":"JWT","alg":"ES256"}"""
        private const val MS_PER_SECOND = 1000L
        private const val LIFETIME_SECONDS = 12L * 60 * 60

        /** The key kept in [database], made and kept first if there is none. */
        fun load(database: WhspDatabase, clock: Clock = Clock.System): VapidKey {
            val q = database.q
            if (q.serverKey(NAME).executeAsOneOrNull() == null) {
                val pair = CryptographyProvider.Default.get(ECDSA).keyPairGenerator(EC.Curve.P256).generateKeyBlocking()
                q.insertServerKey(
                    NAME,
                    pair.privateKey.encodeToByteArrayBlocking(EC.PrivateKey.Format.RAW),
                    pair.publicKey.encodeToByteArrayBlocking(EC.PublicKey.Format.RAW),
                    clock.nowMs(),
                )
            }
            val kept = q.serverKey(NAME).executeAsOne()
            return VapidKey(kept.private_key, kept.public_key)
        }
    }
}
