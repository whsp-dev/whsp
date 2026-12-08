package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WhspAccountCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Keeps this phone registered for wake-ups while an account is open (docs/PROTOCOL.md §4, Devices): after signing in, when the
 * push service gives a new address ([addressSeen]), when the vault's muted topics change, and on starting at most once a day. The
 * server drops the device when the session ends (lock, sign-out, a revoked session), so nothing is sent then; signing out also
 * unregisters from the push service. A registration that can't reach the server is tried again on the next of those; one it
 * refuses is told to [WakeUps].
 */
class PushRegistrar(
    private val session: AccountSession,
    private val api: AccountClient,
    private val push: PushService,
    private val preferences: Preferences,
    scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    private val wakeUps: WakeUps = WakeUps(),
) {
    private val lock = Mutex()

    init {
        scope.launch { follow() }
        scope.launch { wakeUps.retries.collect { register(seen = null, force = true) } }
    }

    /** The push service gave this install's [address] (FCM calls this on its own syncs too): registered when it's new. */
    suspend fun addressSeen(address: String) = register(address)

    private suspend fun follow() {
        var before: SessionState = SessionState.Starting
        session.state.collectLatest { state ->
            val after = before
            before = state
            when (state) {
                is SessionState.Unlocked -> register(seen = null)
                is SessionState.Locked -> forget()
                is SessionState.SignedOut -> {
                    forget()
                    // Signed out here, not just starting signed out.
                    if (after != SessionState.Starting) push.unregister()
                }
                SessionState.Starting -> Unit
            }
        }
    }

    /**
     * Registers the open account's device; [seen] is an address the push service gave, else it's asked for one when due, or at once
     * when [force]d (a place was freed for it).
     */
    private suspend fun register(seen: String?, force: Boolean = false) = lock.withLock {
        val account = session.account ?: return@withLock
        val vault = (session.state.value as? SessionState.Unlocked)?.vault ?: return@withLock
        val muted = vault.topics.filter { it.muted }.map { it.topicId }.sorted()
        val purpose = (listOf(account.accountId) + muted).joinToString(SEPARATOR)
        val now = clock.now().toEpochMilliseconds()
        val due = purpose != preferences.pushRegisteredFor ||
            now - preferences.pushRegisteredAtMs >= REGISTER_EVERY.inWholeMilliseconds
        val newAddress = seen != null && seen != preferences.pushAddress
        if (!due && !force && !newAddress) return@withLock
        val address = seen ?: push.register()
        if (address == null) {
            log.i { "no push address: this phone gets no wake-ups for now" }
            return@withLock
        }
        val deviceId = preferences.deviceId ?: AccountClient.newDeviceId().also { preferences.deviceId = it }
        try {
            val registration = DeviceRegistration(
                push.platform,
                address,
                mutedTopicIds = muted,
                sealedName = WhspAccountCrypto.sealDeviceName(account.vaultDataKey, deviceId, push.deviceName.take(NAME_MAX)),
                pushKeys = push.pushKeys(),
                apnsEnvironment = push.apnsEnvironment,
            )
            api.registerDevice(account.token, deviceId, registration)
            preferences.pushRegisteredFor = purpose
            preferences.pushAddress = address
            preferences.pushRegisteredAtMs = now
            wakeUps.clear()
            log.d { "registered for wake-ups" }
        } catch (e: ServerRefusal) {
            // A revoked token locks; any other refusal (device_limit) leaves this phone without wake-ups until the next try, and
            // the inbox says why.
            log.w(e) { "registering for wake-ups was refused" }
            wakeUps.refused(e)
            session.refused(e)
        } catch (e: Unreachable) {
            // Offline: the next sign-in, new address or start tries again.
            log.i(e) { "registering for wake-ups: no connection, tried again later" }
        }
    }

    private suspend fun forget() = lock.withLock {
        wakeUps.clear()
        preferences.pushRegisteredFor = null
        preferences.pushAddress = null
        preferences.pushRegisteredAtMs = 0
    }

    private companion object {
        val log = WhspLog.logger(LogTag.PUSH)
        val REGISTER_EVERY = 1.days
        const val NAME_MAX = 100
        const val SEPARATOR = ","
    }
}
