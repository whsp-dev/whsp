package dev.whsp.data

import dev.whsp.core.WebPushKeys

/**
 * The platform's push service (FCM on Android, docs/MOBILE.md decision 2; APNs on iOS, docs/IOS.md §2.4): registering this
 * install, only when asked, for the address the server sends to (FCM's installation id, or the APNs device token as hex), and
 * unregistering it. A build without the service's configuration has none, and the app works without wake-ups.
 */
interface PushService {
    /** What the server records this device as (docs/PROTOCOL.md §4, Devices): `android` or `ios`. */
    val platform: String

    /** Which of Apple's two push services this build's token belongs to, `production` or `development`; null off iOS. */
    val apnsEnvironment: String? get() = null

    /** What the account's devices list calls this phone: its model, never a name the person gave it. */
    val deviceName: String

    /** Registers this install and gives its address; null when push isn't set up in this build or can't be reached now. */
    suspend fun register(): String?

    /**
     * The keys the server encrypts this install's pushes for, made once and their private half kept on the phone; null where a
     * push carries nothing to encrypt (Android).
     */
    suspend fun pushKeys(): WebPushKeys? = null

    /** Unregisters this install, so nothing reaches it until it registers again. */
    suspend fun unregister()
}
