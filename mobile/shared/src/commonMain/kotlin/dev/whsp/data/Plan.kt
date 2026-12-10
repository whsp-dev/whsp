package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.ServerRefusal
import dev.whsp.core.AccountStatus

/**
 * The account's plan and the caps it gives, with what the account uses of them (`GET /v1/account`, docs/PROTOCOL.md §6, Plans).
 * The app only shows it: it sells nothing and links to no price (the stores' rules). Failures are thrown as the client throws
 * them ([ServerRefusal], [dev.whsp.client.Unreachable]).
 */
interface Plan {
    /** Reads it from the server; null with no account open. */
    suspend fun read(): AccountStatus?
}

/** [Plan] of the account open in [session], over [api]. */
class ServerPlan(private val session: AccountSession, private val api: AccountClient) : Plan {
    override suspend fun read(): AccountStatus? {
        val account = session.account ?: return null
        return try {
            api.account(account.token)
        } catch (e: ServerRefusal) {
            // A refusal of the token locks the session, as every other request's does.
            session.refused(e)
            throw e
        }
    }
}
