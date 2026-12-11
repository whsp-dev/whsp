package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WebPushKeys
import dev.whsp.push.KeychainException
import dev.whsp.push.PushKeyStore
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSData
import platform.Foundation.NSProcessInfo
import platform.Foundation.iOSAppOnMac
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.registerForRemoteNotifications
import platform.UIKit.unregisterForRemoteNotifications
import platform.posix.memcpy
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds

/**
 * [PushService] on APNs (docs/IOS.md §2.4): the install asks the system to register for remote notifications, and the device
 * token the app delegate is then given ([tokenReceived], from Swift), as lower-case hex, is the address the server sends to
 * (docs/PROTOCOL.md §4, Devices). The pushes are encrypted for this install's push keys ([keys]), which the Notification Service
 * Extension opens them with. [apnsEnvironment] is what the build says (the app's Info.plist, from the configuration that also
 * sets the `aps-environment` entitlement); a build that says neither `production` nor `development` has no push.
 */
class ApnsPushService(private val keys: PushKeyStore, environment: String?) : PushService {
    override val platform: String = DeviceRegistration.PLATFORM_IOS

    // "iPhone": the kind of device, never the name its owner gave it. On a Mac the iPad app runs as is, and UIKit says "iPad" there.
    override val deviceName: String = if (NSProcessInfo.processInfo.iOSAppOnMac) MAC else UIDevice.currentDevice.model

    override val apnsEnvironment: String? = environment?.takeIf { it == DeviceRegistration.APNS_PRODUCTION || it == DeviceRegistration.APNS_DEVELOPMENT }

    @Volatile
    private var waiting: CompletableDeferred<String?>? = null

    override suspend fun register(): String? {
        if (apnsEnvironment == null) return null.also { log.i { "this build names no APNs environment: no push" } }
        // Without keys the server has nothing to encrypt for, and would refuse the registration.
        if (pushKeys() == null) return null
        val token = CompletableDeferred<String?>()
        waiting = token
        withContext(Dispatchers.Main) { UIApplication.sharedApplication.registerForRemoteNotifications() }
        // The system answers through the app delegate, or not at all while it can't reach Apple: the token then comes later, and
        // is registered when it does (PushRegistrar.addressSeen).
        return withTimeoutOrNull(LIMIT) { token.await() }.also { if (it == null) log.i { "no device token for now" } }
    }

    override suspend fun pushKeys(): WebPushKeys? = try {
        keys.keys().registered
    } catch (e: KeychainException) {
        log.w(e) { "the push keys couldn't be kept: no push" }
        null
    }

    override suspend fun unregister() = withContext(Dispatchers.Main) { UIApplication.sharedApplication.unregisterForRemoteNotifications() }

    /** The system registered this install: its device [token], given to a [register] that waits and returned as hex. */
    fun tokenReceived(token: NSData): String = token.toHex().also { waiting?.complete(it) }

    /** The system couldn't register this install (no entitlement in this build, or a simulator that can't): a [register] that waits gets none. */
    fun registrationFailed() {
        waiting?.complete(null)
    }

    private companion object {
        val log = WhspLog.logger(LogTag.PUSH)
        val LIMIT = 10.seconds

        // What the devices list calls a Mac, as UIKit would if it told the truth there.
        const val MAC = "Mac"
    }
}

private const val HEX = "0123456789abcdef"
private const val NIBBLE = 0xF

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toHex(): String {
    val size = length.toInt()
    if (size == 0) return ""
    val bytes = ByteArray(size).apply { usePinned { memcpy(it.addressOf(0), this@toHex.bytes, length) } }
    return buildString(size * 2) {
        bytes.forEach { byte ->
            append(HEX[(byte.toInt() shr 4) and NIBBLE])
            append(HEX[byte.toInt() and NIBBLE])
        }
    }
}
