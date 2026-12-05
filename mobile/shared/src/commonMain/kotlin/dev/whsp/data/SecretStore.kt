package dev.whsp.data

/**
 * A small secret kept on this device, encrypted under a key the platform's keystore holds and never lets out: the Android Keystore
 * on Android (docs/MOBILE.md, decision 4), the Keychain on iOS once iOS is developed. What it keeps is unreadable to a backup or a
 * copy of the app's files. The app keeps one thing in it, the signed-in session ([SessionRecord]).
 */
interface SecretStore {
    /** What [write] last saved, or null when nothing is kept or it no longer opens (the keystore lost its key). */
    suspend fun read(): ByteArray?

    suspend fun write(secret: ByteArray)

    /** Deletes what's kept, and the key with it. */
    suspend fun clear()
}
