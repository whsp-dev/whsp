package dev.whsp.data

import dev.whsp.core.AccountStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A [Plan] the ViewModel tests drive: [status] as the server would give it, on a server that [sells] Pro, or [fails] thrown
 * instead when set. [held] is what it has already read, before any screen asks.
 */
class FakePlan(var status: AccountStatus? = null, var sells: Boolean = true) : Plan {
    var fails: Exception? = null
    val held = MutableStateFlow<PlanStatus?>(null)
    override val current: StateFlow<PlanStatus?> = held.asStateFlow()

    override suspend fun refresh(): AccountStatus? {
        fails?.let { throw it }
        held.value = status?.let { PlanStatus(it, sells) }
        return status
    }
}
