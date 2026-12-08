package dev.whsp.server

import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl
import kotlin.io.encoding.Base64

/**
 * A device to wake: its id in its account, its platform, its push token (a browser's: its subscription endpoint), and the topics it
 * gets no wake-up for. A browser and an iPhone have [pushKeys], which their pushes are encrypted for, and an iPhone its
 * [apnsEnvironment]: which of Apple's two services takes its token.
 */
class PushTarget(
    val deviceId: String,
    val pushToken: String,
    val mutedTopicIds: Set<String>,
    val platform: String = DeviceRegistration.PLATFORM_ANDROID,
    val pushKeys: WebPushKeys? = null,
    val apnsEnvironment: String? = null,
)

/**
 * The devices and browsers that want wake-ups (docs/PROTOCOL.md §4, Devices). Each row belongs to the session that registered it, and the database
 * removes it with that session (`ON DELETE CASCADE`): signing out, a revoked session and a deleted account need no call here. A push
 * token is held by one row: registering it again, from any account, takes it from wherever it was, so a phone that changes account
 * never gets the old one's wake-ups. A row not registered again for [staleAfterMs] is pruned.
 */
class DeviceStore(
    private val database: WhspDatabase,
    private val clock: Clock = Clock.System,
    private val maxDevicesPerAccount: Int = MAX_DEVICES_PER_ACCOUNT,
    private val staleAfterMs: Long = STALE_AFTER_MS,
) {
    private val q get() = database.q

    /**
     * Registers [deviceId] for the account of [session], or registers it again with what [registration] says now: true when it's new.
     * The row is tied to [session] from here on, and its muted topics are replaced.
     */
    fun register(session: AuthedSession, deviceId: String, registration: DeviceRegistration): Boolean {
        validDeviceId(deviceId)
        val token = registration.pushToken
        val tokenShaped = token.length in 1..MAX_PUSH_TOKEN_CHARS && token.none { it.isWhitespace() || it.isISOControl() }
        if (!tokenShaped) badRequest("bad_device", "push_token must be 1 to $MAX_PUSH_TOKEN_CHARS characters with no spaces")
        val platform = registration.platform
        val pushKeys = platformPushKeys(registration)
        val apnsEnvironment = registration.apnsEnvironment.takeIf { platform == DeviceRegistration.PLATFORM_IOS }
        val name = registration.name.trim()
        if (name.isEmpty() || name.length > MAX_NAME_CHARS || name.any { it.isISOControl() }) {
            badRequest("bad_device", "name must be 1 to $MAX_NAME_CHARS characters")
        }
        val muted = registration.mutedTopicIds.distinct()
        if (muted.size > WhspProtocol.MAX_TOPICS_PER_ACCOUNT) {
            badRequest("bad_request", "muted_topic_ids holds at most ${WhspProtocol.MAX_TOPICS_PER_ACCOUNT} topic ids")
        }
        muted.firstOrNull { !WhspCrypto.isValidTopicId(it) }?.let { badRequest("bad_topic_id", "muted_topic_ids holds an invalid topic_id") }

        val accountId = session.accountId
        val now = clock.nowMs()
        return database.db.transactionWithResult {
            q.deleteOtherDeviceWithToken(pushToken = token, accountId = accountId, deviceId = deviceId)
            val exists = q.deviceExists(accountId, deviceId).executeAsOne() > 0
            if (exists) {
                q.updateDevice(session.tokenHash, platform, token, name, now, pushKeys?.p256dh, pushKeys?.auth, apnsEnvironment, accountId, deviceId)
            } else {
                if (q.countOtherDevices(accountId, deviceId).executeAsOne() >= maxDevicesPerAccount) {
                    forbidden("device_limit", "An account has at most $maxDevicesPerAccount devices: sign one out first", maxDevicesPerAccount)
                }
                q.insertDevice(
                    accountId, deviceId, session.tokenHash, platform, token, name, now, now, pushKeys?.p256dh, pushKeys?.auth, apnsEnvironment,
                )
            }
            q.deleteMutedTopics(accountId, deviceId)
            muted.forEach { q.insertMutedTopic(accountId, deviceId, it) }
            !exists
        }
    }

    /** Removes [deviceId] from [accountId]: true when the account had it. Another account's device id is as unknown as a made-up one. */
    fun remove(accountId: String, deviceId: String): Boolean {
        validDeviceId(deviceId)
        return q.deleteDevice(accountId, deviceId).value > 0
    }

    /** The devices of [accountId] that a wake-up may go to, with what each muted. */
    fun targets(accountId: String): List<PushTarget> {
        val muted = q.mutedTopicsForAccount(accountId).executeAsList().groupBy({ it.device_id }, { it.topic_id })
        return q.devicesForAccount(accountId).executeAsList().map {
            val pushKeys = if (it.web_p256dh != null && it.web_auth != null) WebPushKeys(it.web_p256dh, it.web_auth) else null
            PushTarget(it.id, it.push_token, muted[it.id].orEmpty().toSet(), it.platform, pushKeys, it.apns_environment)
        }
    }

    /** Forgets the device holding [pushToken], which its push service says is gone. */
    fun forget(pushToken: String) {
        q.deleteDeviceByToken(pushToken)
    }

    /** Deletes the devices not registered again for [staleAfterMs]; gives how many. */
    fun prune(): Long = q.deleteStaleDevices(clock.nowMs() - staleAfterMs).value

    /**
     * What [registration]'s platform asks of it, and no other platform's fields; gives the keys its pushes are encrypted for, which
     * an Android phone has none of.
     */
    private fun platformPushKeys(registration: DeviceRegistration): WebPushKeys? {
        val token = registration.pushToken
        val ios = registration.platform == DeviceRegistration.PLATFORM_IOS
        if (!ios && (registration.pushKeys != null || registration.apnsEnvironment != null)) {
            badRequest("bad_request", "push_keys and apns_environment are for platform ios only")
        }
        if (ios && registration.webPushKeys != null) badRequest("bad_request", "web_push_keys is for platform web only")
        return when (registration.platform) {
            DeviceRegistration.PLATFORM_ANDROID -> {
                if (registration.webPushKeys != null) badRequest("bad_device", "web_push_keys is for platform web only")
                null
            }
            DeviceRegistration.PLATFORM_WEB -> validWebSubscription(token, registration.webPushKeys)
            DeviceRegistration.PLATFORM_IOS -> validIphone(token, registration.pushKeys, registration.apnsEnvironment)
            else -> badRequest("bad_device", "platform must be android, ios or web")
        }
    }

    /**
     * A browser's subscription: an `https` endpoint on a push service the server knows ([WEB_PUSH_HOSTS]), so a registration can't
     * make the server post to any other address (its own network's above all), and the subscription's P-256 key and 16-byte secret.
     */
    private fun validWebSubscription(endpoint: String, keys: WebPushKeys?): WebPushKeys {
        val url = parseUrl(endpoint)
        val host = url?.host?.lowercase()
        val known = url != null && url.protocol == URLProtocol.HTTPS && url.specifiedPort.let { it == 0 || it == HTTPS_PORT } &&
            url.user == null && host != null && WEB_PUSH_HOSTS.any { host == it || host.endsWith(".$it") }
        if (!known) badRequest("bad_device", "push_token must be an https endpoint of a known push service")
        return validPushKeys("web_push_keys", keys, DeviceRegistration.PLATFORM_WEB)
    }

    /**
     * An iPhone's registration: its APNs device token as lower-case hex (Apple fixes no length: [APNS_TOKEN_HEX_CHARS]), which
     * goes into the URL the server posts to, the keys its pushes are encrypted for, and which of Apple's services takes the token.
     */
    private fun validIphone(token: String, keys: WebPushKeys?, environment: String?): WebPushKeys {
        val hex = token.length in APNS_TOKEN_HEX_CHARS && token.length % 2 == 0 && token.all { it in '0'..'9' || it in 'a'..'f' }
        if (!hex) badRequest("bad_device", "push_token must be an APNs device token: 16 to 200 bytes as lower-case hex")
        if (environment != DeviceRegistration.APNS_PRODUCTION && environment != DeviceRegistration.APNS_DEVELOPMENT) {
            badRequest("bad_device", "apns_environment must be production or development for platform ios")
        }
        return validPushKeys("push_keys", keys, DeviceRegistration.PLATFORM_IOS)
    }

    /** The keys a push is encrypted for, named [field] in the registration: a P-256 public key and a 16-byte secret, as kept. */
    private fun validPushKeys(field: String, keys: WebPushKeys?, platform: String): WebPushKeys {
        if (keys == null) badRequest("bad_device", "$field is required for platform $platform")
        val p256dh = decodeKey(keys.p256dh)
        val auth = decodeKey(keys.auth)
        if (p256dh == null || !WebPushCrypto.isPublicKey(p256dh)) badRequest("bad_device", "$field.p256dh must be a P-256 public key")
        if (auth?.size != WebPushCrypto.AUTH_BYTES) badRequest("bad_device", "$field.auth must be ${WebPushCrypto.AUTH_BYTES} bytes")
        return WebPushKeys(base64Url.encode(p256dh), base64Url.encode(auth))
    }

    private fun decodeKey(text: String): ByteArray? = try {
        lenientBase64Url.decode(text)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun validDeviceId(deviceId: String) {
        if (!DEVICE_ID.matches(deviceId)) badRequest("bad_device", "deviceId must be 8 to 64 of A-Z a-z 0-9 _ -")
    }

    companion object {
        const val MAX_DEVICES_PER_ACCOUNT = WhspProtocol.MAX_DEVICES_PER_ACCOUNT
        const val STALE_AFTER_MS = 60L * 24 * 60 * 60 * 1000
        const val MAX_NAME_CHARS = 100
        const val MAX_PUSH_TOKEN_CHARS = 4096
        private val DEVICE_ID = Regex("^[A-Za-z0-9_-]{8,64}$")
        private const val HTTPS_PORT = 443

        /** An APNs device token is 32 bytes on today's phones and 80 on a simulator; Apple says to assume no length. */
        private val APNS_TOKEN_HEX_CHARS = 32..400
        private val lenientBase64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

        /**
         * The push services browsers subscribe through (docs/PROTOCOL.md §4, Devices), each with its subdomains: Chrome's and the
         * other Chromium browsers', Firefox's, Safari's, and Edge's.
         */
        val WEB_PUSH_HOSTS = listOf("fcm.googleapis.com", "push.services.mozilla.com", "push.apple.com", "notify.windows.com")
    }
}
