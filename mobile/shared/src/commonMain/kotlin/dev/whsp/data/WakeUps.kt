package dev.whsp.data

import dev.whsp.client.ServerRefusal
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the server took this phone for wake-ups ([PushRegistrar]): [refusal] is why it didn't, such as `device_limit` when the
 * account already has as many devices getting notifications as the server allows, so the inbox can say so instead of staying
 * quiet. Cleared by the next registration that goes through, and when the account closes. [retry] asks for a registration now,
 * after a place was freed for this device (Devices, Replace).
 */
class WakeUps {
    private val refused = MutableStateFlow<ServerRefusal?>(null)
    val refusal: StateFlow<ServerRefusal?> = refused.asStateFlow()

    internal fun refused(refusal: ServerRefusal) {
        refused.value = refusal
    }

    private val retried = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Asks for a registration now, whether or not one is due; [PushRegistrar] does it. */
    internal val retries: SharedFlow<Unit> = retried

    /** Registers this device again, now that it may have room. */
    fun retry() {
        retried.tryEmit(Unit)
    }

    internal fun clear() {
        refused.value = null
    }
}
