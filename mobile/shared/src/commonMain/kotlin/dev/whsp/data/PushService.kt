package dev.whsp.data

/**
 * The platform's push service (FCM on Android, docs/MOBILE.md decision 2): this install's token, made only when asked for, and
 * deleting it. A build without the service's configuration has none, and the app works without wake-ups.
 */
interface PushService {
    /** What the server records this device as (docs/PROTOCOL.md §4, Devices): `android`. */
    val platform: String

    /** What the account's devices list calls this phone: its model, never a name the person gave it. */
    val deviceName: String

    /** This install's push token, made if there's none; null when push isn't set up in this build or can't be reached now. */
    suspend fun token(): String?

    /** Deletes the token, so nothing reaches this install until a new one is made. */
    suspend fun deleteToken()
}
