package dev.whsp.push

import dev.whsp.core.PushCrypto
import dev.whsp.core.PushKeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * This install's push keys (docs/PROTOCOL.md §4, Devices), in their keychain [item]: made the first time they're asked for and
 * kept from then on, so the server always encrypts for keys the Notification Service Extension can read. Only the app makes
 * them; the extension reads the item.
 */
class PushKeyStore(private val item: KeychainItem = KeychainItem(KeychainItem.PUSH_KEYS)) {
    private val lock = Mutex()

    /** The keys, made and kept first when there are none, or none that read. */
    suspend fun keys(): PushKeyPair = lock.withLock {
        withContext(Dispatchers.IO) {
            kept() ?: PushCrypto.generateKeys().also { item.write(encodePushKeys(it)) }
        }
    }

    /** Deletes the keys: the next [keys] makes new ones. */
    fun forget() = item.delete()

    private fun kept(): PushKeyPair? = item.read()?.let { bytes ->
        try {
            decodePushKeys(bytes)
        } catch (
            // An item that isn't push keys (written wrong, or by a later format) is replaced: the next registration carries new ones.
            @Suppress("SwallowedException") _: IllegalArgumentException,
        ) {
            null
        }
    }
}
