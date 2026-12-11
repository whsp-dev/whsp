package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.WhspLog
import dev.whsp.core.AccountStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The account's [status] as last read, and whether its server [sells] Pro (an `upgrade_monthly_url` in its `/v1/config`). */
data class PlanStatus(val status: AccountStatus, val sells: Boolean)

/**
 * The account's plan and the caps it gives, with what the account uses of them (`GET /v1/account`, docs/PROTOCOL.md §6, Plans).
 * The app only shows it: it sells nothing and links to no price (the stores' rules). It's kept for as long as the account is open,
 * so Settings has it the moment it opens. Failures are thrown as the client throws them ([ServerRefusal],
 * [dev.whsp.client.Unreachable]).
 */
interface Plan {
    /** The open account's plan as last read: null before it has been, or with no account open. */
    val current: StateFlow<PlanStatus?>

    /** Reads it again from the server and returns it (null with no account open); when that fails, [current] stays as it was. */
    suspend fun refresh(): AccountStatus?
}

private val log = WhspLog.logger(LogTag.SESSION)

/**
 * [Plan] of the account open in [session], over [api]. In [scope], for as long as it runs, it follows the session: read as an
 * account unlocks, so it's there before Settings is opened, and forgotten as it locks or signs out.
 */
class ServerPlan(private val session: AccountSession, private val api: AccountClient, scope: CoroutineScope) : Plan {
    private val held = MutableStateFlow<PlanStatus?>(null)
    override val current: StateFlow<PlanStatus?> = held.asStateFlow()

    // The server's answer doesn't change while the app runs: asked once, when first read.
    private var sells: Boolean? = null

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

    override suspend fun refresh(): AccountStatus? {
        val account = session.account ?: return null
        val status = try {
            api.account(account.token)
        } catch (e: ServerRefusal) {
            // A refusal of the token locks the session, as every other request's does.
            session.refused(e)
            throw e
        }
        val selling = sells()
        // Locked or signed out meanwhile, the plan belongs to an account no longer open: it isn't kept.
        if (selling != null && session.account === account) held.value = PlanStatus(status, selling)
        return status
    }

    /** Whether the server sells Pro, asked once; null when its config couldn't be read, which only keeps [current] as it was. */
    private suspend fun sells(): Boolean? = sells ?: try {
        (session.config().upgradeMonthlyUrl != null).also { sells = it }
    } catch (e: CancellationException) {
        throw e
    } catch (
        // The plan was read: the screens that only want it (a topic's longest expiry, Delete account) still get it.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        log.i { "the server's config wasn't read for the plan (${e::class.simpleName})" }
        null
    }

    private suspend fun refreshQuietly() {
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (
            // No connection, a refusal or an older server: Settings reads it again as it opens.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.i { "the plan wasn't read as the account opened (${e::class.simpleName})" }
        }
    }
}
