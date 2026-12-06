package dev.whsp.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [SecretStore] on the Android Keystore (docs/MOBILE.md, decision 4): an AES-256-GCM key that never leaves the keystore (in
 * hardware where the phone has it) seals the secret, and the sealed bytes, `iv(12) || ciphertext || tag(16)`, go in one file in
 * the app's no-backup folder. A key the keystore lost (the screen lock was removed on some phones, a restore to a new phone) reads
 * as nothing kept: the person signs in again.
 */
class KeystoreSecretStore(context: Context, private val alias: String = DEFAULT_ALIAS) : SecretStore {
    private val file = File(context.noBackupFilesDir, alias)

    override suspend fun read(): ByteArray? = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext null
        try {
            val sealed = file.readBytes()
            val key = existingKey()
            when {
                key == null -> null.also { log.w { "the session's key is gone from the keystore: signing in again" } }
                sealed.size <= IV_BYTES -> null.also { log.w { "the sealed session is cut short: signing in again" } }
                else -> {
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
                    cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
                }
            }
        } catch (e: GeneralSecurityException) {
            // A key the keystore invalidated, or bytes that don't open with it: nothing kept.
            log.w(e) { "the sealed session doesn't open: signing in again" }
            null
        } catch (e: ProviderException) {
            // What some phones' keystores throw instead (unchecked) when the key can't be used.
            log.w(e) { "the keystore can't open the session: signing in again" }
            null
        } catch (e: IOException) {
            log.w(e) { "the sealed session can't be read: signing in again" }
            null
        }
    }

    override suspend fun write(secret: ByteArray) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The keystore picks the IV: a key made with randomized encryption refuses one from outside.
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: newKey())
        val sealed = cipher.iv + cipher.doFinal(secret)
        val next = File(file.parentFile, alias + NEW_SUFFIX)
        next.writeBytes(sealed)
        // A rename within one folder replaces the old file whole, so a crash mid-write never leaves half a session.
        if (!next.renameTo(file)) throw IOException(file.name)
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        if (!file.delete() && file.exists()) log.w { "the sealed session's file couldn't be deleted" }
        try {
            keyStore().deleteEntry(alias)
        } catch (e: GeneralSecurityException) {
            // The file is gone, so the key seals nothing; the next write seals with it again.
            log.w(e) { "the session's key couldn't be deleted from the keystore" }
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? = try {
        (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    } catch (e: GeneralSecurityException) {
        // Read as no key: a read finds nothing kept, and a write makes a new one.
        log.w(e) { "the keystore didn't give the session's key" }
        null
    }

    private fun newKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build(),
        )
        generateKey()
    }

    private companion object {
        val log = WhspLog.logger(LogTag.SECRETS)
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val DEFAULT_ALIAS = "whsp.session"
        const val NEW_SUFFIX = ".new"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BITS = 256
    }
}
