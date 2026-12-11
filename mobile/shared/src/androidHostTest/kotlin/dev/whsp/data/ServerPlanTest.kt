package dev.whsp.data

import dev.whsp.core.AccountPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val ROUNDS = 1000
private const val EMAIL = "alice@example.com"
private const val PASSWORD = "correct horse battery staple"

/** The plan over a real [AccountSession] and the in-memory server: read as the account unlocks, so Settings opens with it. */
class ServerPlanTest {
    private val server = FakeServer()

    private suspend fun CoroutineScope.signedUp(): Pair<AccountSession, ServerPlan> {
        val session = AccountSession(server.client, MemorySecretStore(), MemoryPreferences(), this, iterations = ROUNDS)
        session.state.first { it != SessionState.Starting }
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        session.recoveryKeySaved()
        return session to ServerPlan(session, server.client, this)
    }

    @Test
    fun `the plan is read as the account unlocks and forgotten as it locks`() = runTest {
        val (session, plan) = backgroundScope.signedUp()
        server.plan = AccountPlan.PRO
        session.lock()
        assertNull(plan.current.first { it == null })
        session.signIn(EMAIL, PASSWORD)
        assertEquals(AccountPlan.PRO, plan.current.first { it != null }?.status?.plan)
    }

    @Test
    fun `a refresh keeps what it read`() = runTest {
        val (_, plan) = backgroundScope.signedUp()
        server.plan = AccountPlan.PRO
        assertEquals(AccountPlan.PRO, plan.refresh()?.plan)
        assertEquals(AccountPlan.PRO, plan.current.value?.status?.plan)
    }

    @Test
    fun `a config that can't be read still gives the plan but keeps none`() = runTest {
        val (session, _) = backgroundScope.signedUp()
        server.configFails = true
        server.plan = AccountPlan.PRO
        // Made after the server stopped answering it: it never learnt whether the server sells Pro.
        val plan = ServerPlan(session, server.client, backgroundScope)
        assertEquals(AccountPlan.PRO, plan.refresh()?.plan)
        assertNull(plan.current.value)
    }
}
