package dev.whsp.data

import dev.whsp.core.ServerPublicConfig
import kotlinx.coroutines.flow.StateFlow

/**
 * The account on this phone, as the web's `Session` has it (web/src/lib/app/session.svelte.ts): sign-up, sign-in, lock and sign-out,
 * with the keys made and opened here. The server never sees the password or `vault_data_key`. A refusal is thrown as the client
 * throws it ([dev.whsp.client.ServerRefusal], [dev.whsp.client.Unreachable]); a vault that won't open as [VaultUnreadable].
 */
interface Session {
    val state: StateFlow<SessionState>

    /** What the server allows: open sign-up, and the human check's site key. */
    suspend fun config(): ServerPublicConfig

    /** Makes the account and its empty vault, then signs in with [SessionState.Unlocked.recoveryKey] set: it isn't kept anywhere. */
    suspend fun signUp(email: String, password: String, captchaToken: String?, onStep: (SignInStep) -> Unit = {})

    /** The person saved the recovery key: it's dropped, and the app goes on. */
    fun recoveryKeySaved()

    /** Fetches the vault again (a topic made elsewhere); a revoked token locks. Without a connection the vault held stays. */
    suspend fun refreshVault()

    /** Signs in, or unlocks a locked account with its remembered email. */
    suspend fun signIn(email: String, password: String, onStep: (SignInStep) -> Unit = {})

    /** Forgets the keys here and revokes the token; the email stays, so the password opens the account again. */
    suspend fun lock()

    /** Forgets everything this phone keeps for the account, the cache included, and revokes the token. */
    suspend fun signOut()

    /**
     * Deletes the account on the server once [password] proves it's still the person's (its key, never the password itself), then
     * forgets everything here as [signOut] does, ending at [SessionState.SignedOut] with `deleted`. A wrong password is the
     * server's `invalid_credentials`, and nothing changes.
     */
    suspend fun deleteAccount(password: String)

    /** From the lock screen: forget the remembered email (and the cache), to sign in as someone else. */
    suspend fun forgetEmail()
}
