package dev.whsp.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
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
        val sealed = file.readBytes()
        val key = existingKey() ?: return@withContext null
        try {
            if (sealed.size <= IV_BYTES) return@withContext null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        } catch (_: GeneralSecurityException) {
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
        file.delete()
        keyStore().deleteEntry(alias)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? = try {
        (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    } catch (_: GeneralSecurityException) {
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
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val DEFAULT_ALIAS = "whsp.session"
        const val NEW_SUFFIX = ".new"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BITS = 256
    }
}
