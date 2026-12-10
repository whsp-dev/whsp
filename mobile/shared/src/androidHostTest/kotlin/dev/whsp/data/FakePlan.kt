package dev.whsp.data

import dev.whsp.core.AccountStatus

/** A [Plan] the ViewModel tests drive: [status] as the server would give it, or [fails] thrown instead when set. */
class FakePlan(var status: AccountStatus? = null) : Plan {
    var fails: Exception? = null

    override suspend fun read(): AccountStatus? {
        fails?.let { throw it }
        return status
    }
}
