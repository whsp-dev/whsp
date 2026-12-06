package dev.whsp.data

/**
 * The platform's push service (FCM on Android, docs/MOBILE.md decision 2): registering this install, only when asked, for the
 * address the server sends to (FCM's installation id), and unregistering it. A build without the service's configuration has
 * none, and the app works without wake-ups.
 */
interface PushService {
    /** What the server records this device as (docs/PROTOCOL.md §4, Devices): `android`. */
    val platform: String

    /** What the account's devices list calls this phone: its model, never a name the person gave it. */
    val deviceName: String

    /** Registers this install and gives its address; null when push isn't set up in this build or can't be reached now. */
    suspend fun register(): String?

    /** Unregisters this install, so nothing reaches it until it registers again. */
    suspend fun unregister()
}
