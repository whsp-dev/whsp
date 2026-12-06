package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.core.DeviceRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Keeps this phone registered for wake-ups while an account is open (docs/PROTOCOL.md §4, Devices): after signing in, on every new
 * push token ([tokenChanged]), when the vault's muted topics change, and on starting at most once a day. The server drops the
 * device when the session ends (lock, sign-out, a revoked session), so nothing is sent then; signing out also deletes the push
 * token. A registration that can't reach the server is tried again on the next of those.
 */
class PushRegistrar(
    private val session: AccountSession,
    private val api: AccountClient,
    private val push: PushService,
    private val preferences: Preferences,
    scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) {
    private val lock = Mutex()

    init {
        scope.launch { follow() }
    }

    /** The push service made a new token: registered at once while an account is open. */
    suspend fun tokenChanged(token: String) = register(token)

    private suspend fun follow() {
        var before: SessionState = SessionState.Starting
        session.state.collectLatest { state ->
            val after = before
            before = state
            when (state) {
                is SessionState.Unlocked -> register(known = null)
                is SessionState.Locked -> forget()
                is SessionState.SignedOut -> {
                    forget()
                    // Signed out here, not just starting signed out.
                    if (after != SessionState.Starting) push.deleteToken()
                }
                SessionState.Starting -> Unit
            }
        }
    }

    /** Registers the open account's device; [known] is a new token, which always registers, else the push service's own. */
    private suspend fun register(known: String?) = lock.withLock {
        val account = session.account ?: return@withLock
        val vault = (session.state.value as? SessionState.Unlocked)?.vault ?: return@withLock
        val muted = vault.topics.filter { it.muted }.map { it.topicId }.sorted()
        val purpose = (listOf(account.accountId) + muted).joinToString(SEPARATOR)
        val now = clock.now().toEpochMilliseconds()
        val fresh = now - preferences.pushRegisteredAtMs < REGISTER_EVERY.inWholeMilliseconds
        if (known == null && purpose == preferences.pushRegisteredFor && fresh) return@withLock
        val token = known ?: push.token() ?: return@withLock
        val deviceId = preferences.deviceId ?: AccountClient.newDeviceId().also { preferences.deviceId = it }
        try {
            api.registerDevice(account.token, deviceId, DeviceRegistration(push.platform, token, push.deviceName.take(NAME_MAX), muted))
            preferences.pushRegisteredFor = purpose
            preferences.pushRegisteredAtMs = now
        } catch (e: ServerRefusal) {
            // A revoked token locks; any other refusal (device_limit) leaves this phone without wake-ups until the next try.
            session.refused(e)
        } catch (_: Unreachable) {
            // Offline: the next sign-in, new token or start tries again.
        }
    }

    private suspend fun forget() = lock.withLock {
        preferences.pushRegisteredFor = null
        preferences.pushRegisteredAtMs = 0
    }

    private companion object {
        val REGISTER_EVERY = 1.days
        const val NAME_MAX = 100
        const val SEPARATOR = ","
    }
}
