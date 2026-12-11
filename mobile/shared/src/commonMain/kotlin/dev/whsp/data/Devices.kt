package dev.whsp.data

import androidx.compose.runtime.Immutable
import dev.whsp.client.AccountClient
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.WhspLog
import dev.whsp.core.AccountDevice
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WhspAccountCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One device of the account getting notifications (docs/PROTOCOL.md §4, Devices): an install of the app, or a [browser]. [name] is
 * what it calls itself, opened here with the vault data key; null when it has none or it won't open ("Unnamed device"). When it
 * was added ([createdAtMs]), last active ([registeredAtMs]) and when the server deletes it unless it's active again
 * ([expiresAtMs]). [thisDevice] is this install.
 */
@Immutable
data class Device(
    val id: String,
    val browser: Boolean,
    val name: String?,
    val createdAtMs: Long,
    val registeredAtMs: Long,
    val expiresAtMs: Long,
    val thisDevice: Boolean = false,
)

/** The account's [devices], this one first, and [max], the most the server lets it have (null: no limit). */
@Immutable
data class DeviceList(val devices: List<Device>, val max: Int?) {
    /** Whether every place is taken: never with no limit. */
    val full: Boolean get() = max != null && devices.size >= max

    /** Whether this install is among them, so it holds a place. */
    val holdsPlace: Boolean get() = devices.any { it.thisDevice }

    /** The device inactive the longest, never this one: what to replace when there's no room (registered, then added, first). */
    val suggestion: Device? get() = devices.filterNot { it.thisDevice }.minWithOrNull(compareBy({ it.registeredAtMs }, { it.createdAtMs }))
}

/**
 * The account's devices, for seeing and removing them (PLAN.md L5). The list comes from the server with each name sealed, and is
 * opened here; the server never reads one. Removing another device signs it out there. Failures are thrown as the client throws
 * them ([ServerRefusal], [dev.whsp.client.Unreachable]).
 */
interface Devices {
    /** The list as last read, or null before it has been. */
    val list: StateFlow<DeviceList?>

    /** Reads the list again from the server. */
    suspend fun refresh(): DeviceList

    /** Removes device [id] from the account, which signs it out there; one already gone is no error. */
    suspend fun remove(id: String)

    /** Removes device [id] to make room, then registers this one for notifications again ([WakeUps.retry]). */
    suspend fun replace(id: String)
}

private val log = WhspLog.logger(LogTag.SESSION)

/**
 * [Devices] of the account open in [session], over [api]; this install is the one [preferences] keeps the id of. In [scope], for as
 * long as it runs, it follows the session: listed as an account unlocks, so Settings opens with its count, and forgotten as it
 * locks or signs out.
 */
class AccountDevices(
    private val session: AccountSession,
    private val api: AccountClient,
    private val preferences: Preferences,
    private val wakeUps: WakeUps,
    scope: CoroutineScope,
) : Devices {
    private val held = MutableStateFlow<DeviceList?>(null)
    override val list: StateFlow<DeviceList?> = held.asStateFlow()

    init {
        scope.launch {
            var open: String? = null
            session.state.map { (it as? SessionState.Unlocked)?.accountId }.distinctUntilChanged().collect { id ->
                if (id != open) held.value = null
                if (id != null && id != open) refreshQuietly()
                open = id
            }
        }
    }

    override suspend fun refresh(): DeviceList {
        val account = session.account ?: return DeviceList(emptyList(), null).also { held.value = null }
        val answer = act { api.devices(account.token) }
        val mine = preferences.deviceId
        val devices = answer.devices
            .map { it.opened(account.vaultDataKey, mine) }
            .sortedByDescending { it.thisDevice }
        // Locked or signed out meanwhile, the list belongs to an account no longer open: it isn't kept.
        return DeviceList(devices, answer.maxDeviceCount).also { if (session.account === account) held.value = it }
    }

    private suspend fun refreshQuietly() {
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (
            // No connection or a refusal: Settings and Devices list them again as they open.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.i { "the devices weren't listed as the account opened (${e::class.simpleName})" }
        }
    }

    override suspend fun remove(id: String) {
        val account = session.account ?: return
        act { api.removeDevice(account.token, id) }
        held.update { list -> list?.copy(devices = list.devices.filterNot { it.id == id }) }
    }

    override suspend fun replace(id: String) {
        remove(id)
        wakeUps.retry()
    }

    /** Runs [call]; a refusal of the token locks the session, as every other request's does. */
    private suspend fun <T> act(call: suspend () -> T): T = try {
        call()
    } catch (e: ServerRefusal) {
        session.refused(e)
        throw e
    }
}

/** This device as the list shows it, its name opened with [vaultDataKey]; one that won't open is unnamed. */
private suspend fun AccountDevice.opened(vaultDataKey: ByteArray, mine: String?): Device {
    val name = sealedName?.let { sealed ->
        try {
            WhspAccountCrypto.openDeviceName(vaultDataKey, id, sealed)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Sealed for another device or with another key, or not base64url: shown unnamed, as the protocol says.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.i { "a device's name doesn't open (${e::class.simpleName}): shown unnamed" }
            null
        }
    }
    return Device(id, platform == DeviceRegistration.PLATFORM_WEB, name, createdAtMs, registeredAtMs, expiresAtMs, thisDevice = id == mine)
}
