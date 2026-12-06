package dev.whsp.server

import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl
import kotlin.io.encoding.Base64

/**
 * A device to wake: its id in its account, its platform, its push token (a browser's: its subscription endpoint, with [webPushKeys]),
 * and the topics it gets no wake-up for.
 */
class PushTarget(
    val deviceId: String,
    val pushToken: String,
    val mutedTopicIds: Set<String>,
    val platform: String = DeviceRegistration.PLATFORM_ANDROID,
    val webPushKeys: WebPushKeys? = null,
)

/**
 * The phones and browsers that want wake-ups (docs/PROTOCOL.md §4, Devices). Each row belongs to the session that registered it, and the database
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
        val webKeys = when (registration.platform) {
            DeviceRegistration.PLATFORM_ANDROID -> {
                if (registration.webPushKeys != null) badRequest("bad_device", "web_push_keys is for platform web only")
                null
            }
            DeviceRegistration.PLATFORM_WEB -> validWebSubscription(token, registration.webPushKeys)
            else -> badRequest("bad_device", "platform must be android or web")
        }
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
                q.updateDevice(session.tokenHash, registration.platform, token, name, now, webKeys?.p256dh, webKeys?.auth, accountId, deviceId)
            } else {
                if (q.countOtherDevices(accountId, deviceId).executeAsOne() >= maxDevicesPerAccount) {
                    forbidden("device_limit", "An account has at most $maxDevicesPerAccount devices: sign one out first", maxDevicesPerAccount)
                }
                q.insertDevice(accountId, deviceId, session.tokenHash, registration.platform, token, name, now, now, webKeys?.p256dh, webKeys?.auth)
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
            val webKeys = if (it.web_p256dh != null && it.web_auth != null) WebPushKeys(it.web_p256dh, it.web_auth) else null
            PushTarget(it.id, it.push_token, muted[it.id].orEmpty().toSet(), it.platform, webKeys)
        }
    }

    /** Forgets the device holding [pushToken], which its push service says is gone. */
    fun forget(pushToken: String) {
        q.deleteDeviceByToken(pushToken)
    }

    /** Deletes the devices not registered again for [staleAfterMs]; gives how many. */
    fun prune(): Long = q.deleteStaleDevices(clock.nowMs() - staleAfterMs).value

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
        if (keys == null) badRequest("bad_device", "web_push_keys is required for platform web")
        val p256dh = decodeKey(keys.p256dh)
        val auth = decodeKey(keys.auth)
        if (p256dh == null || !WebPushCrypto.isPublicKey(p256dh)) badRequest("bad_device", "web_push_keys.p256dh must be a P-256 public key")
        if (auth?.size != WebPushCrypto.AUTH_BYTES) badRequest("bad_device", "web_push_keys.auth must be ${WebPushCrypto.AUTH_BYTES} bytes")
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
        private val lenientBase64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

        /**
         * The push services browsers subscribe through (docs/PROTOCOL.md §4, Devices), each with its subdomains: Chrome's and the
         * other Chromium browsers', Firefox's, Safari's, and Edge's.
         */
        val WEB_PUSH_HOSTS = listOf("fcm.googleapis.com", "push.services.mozilla.com", "push.apple.com", "notify.windows.com")
    }
}
