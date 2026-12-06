package dev.whsp.data

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Few PBKDF2 rounds: the tests are about the session, and core's vectors pin the derivation at the real count.
private const val ROUNDS = 1000
private const val EMAIL = "alice@example.com"
private const val PASSWORD = "correct horse battery staple"

class AccountSessionTest {
    private val server = FakeServer()
    private val store = MemorySecretStore()
    private val preferences = MemoryPreferences()
    private var cacheForgotten = 0

    private suspend fun CoroutineScope.started(): AccountSession {
        val session = AccountSession(server.client, store, preferences, this, forgetCache = { cacheForgotten++ }, iterations = ROUNDS)
        session.state.first { it != SessionState.Starting }
        return session
    }

    private suspend fun CoroutineScope.signedUp(): AccountSession = started().also {
        it.signUp(EMAIL, PASSWORD, captchaToken = null)
        it.recoveryKeySaved()
    }

    @Test
    fun `a new phone starts signed out`() = runTest {
        assertEquals(SessionState.SignedOut(), backgroundScope.started().state.value)
    }

    @Test
    fun `sign-up opens the account with its recovery key until it is saved`() = runTest {
        val session = backgroundScope.started()
        val steps = mutableListOf<SignInStep>()
        session.signUp(EMAIL, PASSWORD, captchaToken = null) { steps += it }
        val unlocked = assertIs<SessionState.Unlocked>(session.state.value)
        assertEquals(EMAIL, unlocked.email)
        assertTrue(unlocked.recoveryKey.orEmpty().startsWith("whsp_rec_"))
        assertEquals(listOf(SignInStep.DerivingKeys, SignInStep.Checking, SignInStep.Opening), steps)
        session.recoveryKeySaved()
        assertNull(assertIs<SessionState.Unlocked>(session.state.value).recoveryKey)
    }

    @Test
    fun `the sealed session holds no password and no recovery key`() = runTest {
        val session = backgroundScope.started()
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        val recoveryKey = assertNotNull(assertIs<SessionState.Unlocked>(session.state.value).recoveryKey)
        val sealed = assertNotNull(store.bytes).decodeToString()
        assertTrue(PASSWORD !in sealed)
        assertTrue(recoveryKey !in sealed)
        assertEquals(EMAIL, preferences.email)
    }

    @Test
    fun `a sealed session opens again without the password`() = runTest {
        backgroundScope.signedUp()
        val again = backgroundScope.started()
        assertEquals(EMAIL, assertIs<SessionState.Unlocked>(again.state.value).email)
    }

    @Test
    fun `a sealed session still opens offline`() = runTest {
        backgroundScope.signedUp()
        server.unreachable = true
        assertIs<SessionState.Unlocked>(backgroundScope.started().state.value)
    }

    @Test
    fun `a session the server ended locks the app on launch saying so`() = runTest {
        backgroundScope.signedUp()
        server.revokeAll()
        val again = backgroundScope.started()
        again.state.first { it !is SessionState.Unlocked }
        assertEquals(SessionState.Locked(EMAIL, expired = true), again.state.value)
        assertNull(store.bytes)
    }

    @Test
    fun `a sealed record that no longer opens is dropped`() = runTest {
        preferences.email = EMAIL
        store.bytes = "not a session".encodeToByteArray()
        assertEquals(SessionState.Locked(EMAIL), backgroundScope.started().state.value)
        assertNull(store.bytes)
    }

    @Test
    fun `a vault the server gives that does not open keeps the sealed one open`() = runTest {
        backgroundScope.signedUp()
        server.vaultGiven = "not a vault"
        val again = backgroundScope.started()
        again.refreshVault()
        assertEquals(EMAIL, assertIs<SessionState.Unlocked>(again.state.value).email)
        assertNotNull(store.bytes)
    }

    @Test
    fun `lock forgets the keys and revokes the token but keeps the email`() = runTest {
        val session = backgroundScope.signedUp()
        session.lock()
        assertEquals(SessionState.Locked(EMAIL), session.state.value)
        assertNull(store.bytes)
        assertEquals(EMAIL, preferences.email)
        assertEquals(1, server.revoked.size)
        assertEquals(0, cacheForgotten)
    }

    @Test
    fun `the password unlocks a locked account`() = runTest {
        val session = backgroundScope.signedUp()
        session.lock()
        session.signIn(EMAIL, PASSWORD)
        assertEquals(EMAIL, assertIs<SessionState.Unlocked>(session.state.value).email)
        assertNotNull(store.bytes)
    }

    @Test
    fun `a wrong password is refused and nothing is kept`() = runTest {
        val session = backgroundScope.signedUp()
        session.lock()
        val refusal = assertFailsWith<ServerRefusal> { session.signIn(EMAIL, "not the password") }
        assertEquals(ErrorCode.INVALID_CREDENTIALS, refusal.code)
        assertEquals(SessionState.Locked(EMAIL), session.state.value)
        assertNull(store.bytes)
    }

    @Test
    fun `deleting the account with the password removes it and forgets everything here`() = runTest {
        val session = backgroundScope.signedUp()
        session.deleteAccount(PASSWORD)
        assertEquals(SessionState.SignedOut(deleted = true), session.state.value)
        assertTrue(!server.hasAccount(EMAIL))
        assertNull(store.bytes)
        assertNull(preferences.email)
        assertEquals(1, cacheForgotten)
    }

    @Test
    fun `a wrong password deletes nothing and keeps the account open`() = runTest {
        val session = backgroundScope.signedUp()
        val refusal = assertFailsWith<ServerRefusal> { session.deleteAccount("not the password") }
        assertEquals(ErrorCode.INVALID_CREDENTIALS, refusal.code)
        assertIs<SessionState.Unlocked>(session.state.value)
        assertTrue(server.hasAccount(EMAIL))
        assertNotNull(store.bytes)
    }

    @Test
    fun `sign-out forgets the email and the cache and revokes the token`() = runTest {
        val session = backgroundScope.signedUp()
        session.signOut()
        assertEquals(SessionState.SignedOut(), session.state.value)
        assertNull(store.bytes)
        assertNull(preferences.email)
        assertEquals(1, cacheForgotten)
        assertEquals(1, server.revoked.size)
    }

    @Test
    fun `lock still ends here when the server cannot be reached`() = runTest {
        val session = backgroundScope.signedUp()
        server.unreachable = true
        session.lock()
        assertEquals(SessionState.Locked(EMAIL), session.state.value)
        assertNull(store.bytes)
    }

    @Test
    fun `switching account from the lock screen forgets the email`() = runTest {
        val session = backgroundScope.signedUp()
        session.lock()
        session.forgetEmail()
        assertEquals(SessionState.SignedOut(), session.state.value)
        assertNull(preferences.email)
    }

    @Test
    fun `a refused token locks the open account saying the session ended`() = runTest {
        val session = backgroundScope.signedUp()
        session.refused(ServerRefusal(401, ErrorCode.INVALID_TOKEN, "invalid token"))
        assertEquals(SessionState.Locked(EMAIL, expired = true), session.state.value)
    }

    @Test
    fun `other refusals leave the account open`() = runTest {
        val session = backgroundScope.signedUp()
        session.refused(ServerRefusal(409, ErrorCode.VAULT_CONFLICT, "conflict"))
        assertIs<SessionState.Unlocked>(session.state.value)
    }
}
