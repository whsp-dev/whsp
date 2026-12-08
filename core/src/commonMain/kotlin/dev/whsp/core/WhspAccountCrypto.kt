package dev.whsp.core

import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64

/** Split master keys derived client-side from `(email, password)`. */
data class DerivedMasterKeys(val authKey: String, val passwordUnlockKey: ByteArray)

/** Split recovery keys derived client-side from a one-time `whsp_rec_...` key. */
data class DerivedRecoveryKeys(val recoveryAuthKey: String, val recoveryUnlockKey: ByteArray)

/**
 * Zero-knowledge account, encrypted Topic Vault, Recovery Key, and browser-CLI pairing crypto.
 *
 * Uses PBKDF2-HMAC-SHA256 (600k rounds) + HKDF-SHA256 + AES-256-GCM + ECDH P-256 so WebCrypto
 * (`crypto.subtle`) and Kotlin Multiplatform stay 100% byte-for-byte compatible.
 */
object WhspAccountCrypto {
    private const val KEY_BYTES = 32
    private const val KDF_SALT_PREFIX = "whsp-kdf-v1:"
    private const val AUTH_INFO = "whsp-auth-v1"
    private const val VAULT_UNLOCK_INFO = "whsp-vault-v1"
    private const val RECOVERY_AUTH_INFO = "whsp-recovery-auth-v1"
    private const val RECOVERY_WRAP_INFO = "whsp-recovery-wrap-v1"
    private const val WRAP_AAD_PREFIX = "whsp-wrap-v1:"
    private const val VAULT_AAD = "whsp-vault-v1"
    private const val PAIR_PREFIX = "whsp-pair-v1:"
    private const val DEVICE_NAME_AAD_PREFIX = "whsp-device-name-v1:"

    private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val provider: CryptographyProvider by lazy { CryptographyProvider.Default }
    private val pbkdf2 by lazy { provider.get(PBKDF2) }
    private val hkdf by lazy { provider.get(HKDF) }
    private val aesGcm by lazy { provider.get(AES.GCM) }
    private val ecdh by lazy { provider.get(ECDH) }

    fun normalizeEmail(email: String): String = email.trim().lowercase()

    fun normalizeUserCode(code: String): String {
        val clean = code.uppercase().filter { it.isLetterOrDigit() }
        return if (clean.length == 8) "${clean.substring(0, 4)}-${clean.substring(4, 8)}" else code.trim().uppercase()
    }

    fun encodeKeyBase64Url(keyBytes: ByteArray): String {
        require(keyBytes.size == KEY_BYTES) { "Expected $KEY_BYTES-byte key, got ${keyBytes.size}" }
        return b64.encode(keyBytes)
    }

    fun decodeKeyBase64Url(encoded: String): ByteArray {
        val bytes = b64.decode(encoded)
        require(bytes.size == KEY_BYTES) { "Expected $KEY_BYTES-byte key, got ${bytes.size}" }
        return bytes
    }

    /**
     * Derives `authKey` (sent to server over TLS) and `passwordUnlockKey` (strictly client-side)
     * from `(email, password)`.
     */
    suspend fun deriveMasterKeys(email: String, password: String, iterations: Int = WhspProtocol.PBKDF2_ITERATIONS): DerivedMasterKeys {
        require(iterations > 0) { "PBKDF2 iterations must be positive" }
        val normalized = normalizeEmail(email)
        require(normalized.isNotEmpty()) { "Email cannot be blank" }
        require(password.isNotEmpty()) { "Password cannot be blank" }

        val salt = (KDF_SALT_PREFIX + normalized).encodeToByteArray()
        val masterKey = pbkdf2.secretDerivation(
            digest = SHA256,
            iterations = iterations,
            outputSize = KEY_BYTES.bytes,
            salt = salt,
        ).deriveSecretToByteArray(password.encodeToByteArray())

        val authBytes = hkdfExpand(masterKey, AUTH_INFO)
        val unlockBytes = hkdfExpand(masterKey, VAULT_UNLOCK_INFO)
        return DerivedMasterKeys(
            authKey = b64.encode(authBytes),
            passwordUnlockKey = unlockBytes,
        )
    }

    fun generateVaultDataKey(): ByteArray = CryptographyRandom.nextBytes(KEY_BYTES)

    fun generateRecoveryKey(): String = WhspProtocol.REC_PREFIX + b64.encode(CryptographyRandom.nextBytes(KEY_BYTES))

    /** Derives server verifier key (`recoveryAuthKey`) and client unwrap key (`recoveryUnlockKey`). */
    suspend fun deriveRecoveryKeys(recoveryKey: String): DerivedRecoveryKeys {
        val trimmed = recoveryKey.trim()
        require(trimmed.startsWith(WhspProtocol.REC_PREFIX)) {
            "Recovery key must start with ${WhspProtocol.REC_PREFIX}"
        }
        val raw = b64.decode(trimmed.removePrefix(WhspProtocol.REC_PREFIX))
        require(raw.size == KEY_BYTES) { "Invalid recovery key length: ${raw.size}" }

        val authBytes = hkdfExpand(raw, RECOVERY_AUTH_INFO)
        val unlockBytes = hkdfExpand(raw, RECOVERY_WRAP_INFO)
        return DerivedRecoveryKeys(
            recoveryAuthKey = b64.encode(authBytes),
            recoveryUnlockKey = unlockBytes,
        )
    }

    /** Wraps the 32-byte `vaultDataKey` with [wrappingKey] under AES-256-GCM and AAD `whsp-wrap-v1:<purpose>`. */
    suspend fun wrapVaultDataKey(wrappingKey: ByteArray, vaultDataKey: ByteArray, purpose: String): String {
        require(wrappingKey.size == KEY_BYTES) { "Wrapping key must be 32 bytes" }
        require(vaultDataKey.size == KEY_BYTES) { "Vault data key must be 32 bytes" }
        require(purpose == "password" || purpose == "recovery") { "Unsupported wrap purpose: $purpose" }

        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, wrappingKey)
        val aad = (WRAP_AAD_PREFIX + purpose).encodeToByteArray()
        val gcmBytes = key.cipher().encrypt(vaultDataKey, associatedData = aad)
        return b64.encode(gcmBytes)
    }

    /** Unwraps the 32-byte `vaultDataKey` using [wrappingKey] and expected [purpose]. */
    suspend fun unwrapVaultDataKey(wrappingKey: ByteArray, wrappedKey: String, purpose: String): ByteArray {
        require(wrappingKey.size == KEY_BYTES) { "Wrapping key must be 32 bytes" }
        require(purpose == "password" || purpose == "recovery") { "Unsupported wrap purpose: $purpose" }

        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, wrappingKey)
        val aad = (WRAP_AAD_PREFIX + purpose).encodeToByteArray()
        val raw = b64.decode(wrappedKey)
        val unwrapped = key.cipher().decrypt(raw, associatedData = aad)
        require(unwrapped.size == KEY_BYTES) { "Invalid unwrapped vault data key size" }
        return unwrapped
    }

    /**
     * Encrypts the client's [TopicVault] JSON under [vaultDataKey] using AES-256-GCM. Throws [NewerVaultException] for a vault newer
     * than this client knows, which it never writes.
     */
    suspend fun encryptVault(vaultDataKey: ByteArray, vault: TopicVault): String {
        if (!vault.isEditable) throw NewerVaultException(vault.version)
        return sealVault(vaultDataKey, json.encodeToString(vault))
    }

    /** Decrypts [encryptedVault] back into a [TopicVault] using [vaultDataKey]. Fields this version doesn't know are dropped. */
    suspend fun decryptVault(vaultDataKey: ByteArray, encryptedVault: String): TopicVault =
        json.decodeFromString<TopicVault>(openVault(vaultDataKey, encryptedVault))

    /**
     * Encrypts a vault given as a JSON object, as [encryptVault] does. A client that changes one part of a vault and writes the rest
     * back as it read it ([decryptVaultJson]) keeps the fields a newer client added.
     */
    suspend fun encryptVaultJson(vaultDataKey: ByteArray, vault: JsonObject): String {
        val version = vaultVersion(vault)
        if (version > WhspProtocol.VAULT_VERSION) throw NewerVaultException(version)
        return sealVault(vaultDataKey, vault.toString())
    }

    /**
     * The `version` of a vault given as its JSON object: [WhspProtocol.VAULT_VERSION] when it has none, and [Int.MAX_VALUE] when it
     * isn't a whole number, so a vault no client could have meant is never written either.
     */
    fun vaultVersion(vault: JsonObject): Int {
        val version = vault["version"] ?: return WhspProtocol.VAULT_VERSION
        return ((version as? JsonPrimitive)?.takeIf { !it.isString })?.intOrNull ?: Int.MAX_VALUE
    }

    /** Decrypts [encryptedVault] to its JSON object, every field kept. */
    suspend fun decryptVaultJson(vaultDataKey: ByteArray, encryptedVault: String): JsonObject =
        json.parseToJsonElement(openVault(vaultDataKey, encryptedVault)).jsonObject

    /** Seals vault JSON with no version check: only [encryptVault] and [encryptVaultJson], and the vector test's newer vault. */
    internal suspend fun sealVault(vaultDataKey: ByteArray, plaintext: String): String {
        require(vaultDataKey.size == KEY_BYTES) { "Vault data key must be 32 bytes" }
        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, vaultDataKey)
        val gcmBytes = key.cipher().encrypt(plaintext.encodeToByteArray(), associatedData = VAULT_AAD.encodeToByteArray())
        return b64.encode(gcmBytes)
    }

    private suspend fun openVault(vaultDataKey: ByteArray, encryptedVault: String): String {
        require(vaultDataKey.size == KEY_BYTES) { "Vault data key must be 32 bytes" }
        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, vaultDataKey)
        return key.cipher().decrypt(b64.decode(encryptedVault), associatedData = VAULT_AAD.encodeToByteArray()).decodeToString()
    }

    /**
     * Seals a device's [name] under [vaultDataKey] for `sealed_name` (docs/PROTOCOL.md §4, Devices): AES-256-GCM, bound to
     * [deviceId] by its associated data, so the server can't move one device's name onto another. Only the account's devices can
     * read it. [name] is 1 to [WhspProtocol.MAX_DEVICE_NAME_LENGTH] UTF-16 code units.
     */
    suspend fun sealDeviceName(vaultDataKey: ByteArray, deviceId: String, name: String): String {
        require(vaultDataKey.size == KEY_BYTES) { "Vault data key must be 32 bytes" }
        require(name.length in 1..WhspProtocol.MAX_DEVICE_NAME_LENGTH) { "A device name is 1 to ${WhspProtocol.MAX_DEVICE_NAME_LENGTH} characters" }
        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, vaultDataKey)
        return b64.encode(key.cipher().encrypt(name.encodeToByteArray(), associatedData = deviceNameAad(deviceId)))
    }

    /** Opens a `sealed_name` [sealDeviceName] made for [deviceId]; throws when it was sealed for another device or another key. */
    suspend fun openDeviceName(vaultDataKey: ByteArray, deviceId: String, sealedName: String): String {
        require(vaultDataKey.size == KEY_BYTES) { "Vault data key must be 32 bytes" }
        val key = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, vaultDataKey)
        return key.cipher().decrypt(b64.decode(sealedName), associatedData = deviceNameAad(deviceId)).decodeToString()
    }

    private fun deviceNameAad(deviceId: String): ByteArray = (DEVICE_NAME_AAD_PREFIX + deviceId).encodeToByteArray()

    /** Generates a transient P-256 keypair used for one `whsp login` browser-to-CLI pairing exchange. */
    suspend fun generatePairingKeyPair(): PairingKeyPair {
        val pair = ecdh.keyPairGenerator(EC.Curve.P256).generateKey()
        val rawPub = pair.publicKey.encodeToByteArray(EC.PublicKey.Format.RAW)
        val rawPriv = pair.privateKey.encodeToByteArray(EC.PrivateKey.Format.RAW)
        require(rawPub.size == 65) { "Expected 65-byte P-256 public key" }
        require(rawPriv.size == 32) { "Expected 32-byte P-256 private scalar" }
        return PairingKeyPair(
            publicKey = WhspProtocol.PAIR_PUB_PREFIX + b64.encode(rawPub),
            privateKey = WhspProtocol.PAIR_SEC_PREFIX + b64.encode(WhspCrypto.packKeyPairBytes(rawPub, rawPriv)),
        )
    }

    /**
     * Encrypts [bundle] to [cliPublicKey] bound to [userCode] via ephemeral ECDH P-256 + HKDF-SHA256 + AES-256-GCM.
     */
    suspend fun sealDeviceBundle(cliPublicKey: String, userCode: String, bundle: DeviceBundlePayload): String {
        require(cliPublicKey.startsWith(WhspProtocol.PAIR_PUB_PREFIX)) {
            "CLI public key must start with ${WhspProtocol.PAIR_PUB_PREFIX}"
        }
        val normCode = normalizeUserCode(userCode)
        val cliRawPub = b64.decode(cliPublicKey.removePrefix(WhspProtocol.PAIR_PUB_PREFIX))
        require(cliRawPub.size == 65) { "Invalid CLI pairing public key length: ${cliRawPub.size}" }

        val cliPub = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, cliRawPub)
        val ephPair = ecdh.keyPairGenerator(EC.Curve.P256).generateKey()
        val ephRawPub = ephPair.publicKey.encodeToByteArray(EC.PublicKey.Format.RAW)
        val sharedSecret = ephPair.privateKey.sharedSecretGenerator().generateSharedSecretToByteArray(cliPub)

        val aesKeyBytes = hkdf.secretDerivation(
            digest = SHA256,
            outputSize = KEY_BYTES.bytes,
            salt = cliRawPub,
            info = (PAIR_PREFIX + normCode + ":").encodeToByteArray() + ephRawPub,
        ).deriveSecretToByteArray(sharedSecret)

        val aesKey = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, aesKeyBytes)
        val plaintext = json.encodeToString(bundle).encodeToByteArray()
        val aad = (PAIR_PREFIX + normCode).encodeToByteArray()
        val gcmBytes = aesKey.cipher().encrypt(plaintext, associatedData = aad)

        val out = ByteArray(1 + 2 + ephRawPub.size + gcmBytes.size)
        out[0] = WhspProtocol.VERSION.toByte()
        writeU16(out, 1, ephRawPub.size)
        ephRawPub.copyInto(out, destinationOffset = 3)
        gcmBytes.copyInto(out, destinationOffset = 3 + ephRawPub.size)
        return b64.encode(out)
    }

    /** Decrypts [sealedBundle] generated for [cliPrivateKey] and bound to [userCode]. */
    suspend fun openDeviceBundle(cliPrivateKey: String, userCode: String, sealedBundle: String): DeviceBundlePayload {
        require(cliPrivateKey.startsWith(WhspProtocol.PAIR_SEC_PREFIX)) {
            "CLI private key must start with ${WhspProtocol.PAIR_SEC_PREFIX}"
        }
        val normCode = normalizeUserCode(userCode)
        val (cliRawPub, cliRawPriv) =
            WhspCrypto.unpackKeyPairBytes(b64.decode(cliPrivateKey.removePrefix(WhspProtocol.PAIR_SEC_PREFIX)))
        require(cliRawPub.size == 65) { "Invalid CLI pairing public key length: ${cliRawPub.size}" }
        require(cliRawPriv.size == 32) { "Invalid CLI pairing private key length: ${cliRawPriv.size}" }

        val cliPriv = ecdh.privateKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PrivateKey.Format.RAW, cliRawPriv)

        val raw = b64.decode(sealedBundle)
        require(raw.size >= 4) { "Sealed bundle too short" }
        require(raw[0].toInt() == WhspProtocol.VERSION) { "Unsupported pairing bundle version: ${raw[0].toInt()}" }

        val ephLen = readU16(raw, 1)
        require(ephLen == 65 && 3 + ephLen < raw.size) { "Invalid ephemeral pairing key length: $ephLen" }
        val ephRawPub = raw.copyOfRange(3, 3 + ephLen)
        val gcmBytes = raw.copyOfRange(3 + ephLen, raw.size)

        val ephPub = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, ephRawPub)
        val sharedSecret = cliPriv.sharedSecretGenerator().generateSharedSecretToByteArray(ephPub)

        val aesKeyBytes = hkdf.secretDerivation(
            digest = SHA256,
            outputSize = KEY_BYTES.bytes,
            salt = cliRawPub,
            info = (PAIR_PREFIX + normCode + ":").encodeToByteArray() + ephRawPub,
        ).deriveSecretToByteArray(sharedSecret)

        val aesKey = aesGcm.keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, aesKeyBytes)
        val aad = (PAIR_PREFIX + normCode).encodeToByteArray()
        val plaintext = aesKey.cipher().decrypt(gcmBytes, associatedData = aad)
        return json.decodeFromString<DeviceBundlePayload>(plaintext.decodeToString())
    }

    private suspend fun hkdfExpand(ikm: ByteArray, info: String): ByteArray = hkdf.secretDerivation(
        digest = SHA256,
        outputSize = KEY_BYTES.bytes,
        salt = ByteArray(0),
        info = info.encodeToByteArray(),
    ).deriveSecretToByteArray(ikm)

    private fun writeU16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun readU16(buf: ByteArray, offset: Int): Int = ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
}
