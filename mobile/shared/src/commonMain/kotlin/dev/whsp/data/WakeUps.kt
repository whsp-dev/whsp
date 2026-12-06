package dev.whsp.data

import dev.whsp.client.ServerRefusal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the server took this phone for wake-ups ([PushRegistrar]): [refusal] is why it didn't, such as `device_limit` when the
 * account already has as many devices getting notifications as the server allows, so the inbox can say so instead of staying
 * quiet. Cleared by the next registration that goes through, and when the account closes.
 */
class WakeUps {
    private val refused = MutableStateFlow<ServerRefusal?>(null)
    val refusal: StateFlow<ServerRefusal?> = refused.asStateFlow()

    internal fun refused(refusal: ServerRefusal) {
        refused.value = refusal
    }

    internal fun clear() {
        refused.value = null
    }
}
