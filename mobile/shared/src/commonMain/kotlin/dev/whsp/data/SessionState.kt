package dev.whsp.data

import androidx.compose.runtime.Immutable
import dev.whsp.core.TopicVault

/** Where the app's account stands ([Session.state]); the app shows sign-in or the inbox from it. */
@Immutable
sealed interface SessionState {
    /** Reading what the keystore keeps, at launch. */
    data object Starting : SessionState

    /** Nobody is signed in. [deleted]: this phone just deleted the account, so sign-in can say so. */
    data class SignedOut(val deleted: Boolean = false) : SessionState

    /**
     * The keys are gone and the email stays, so the password opens the account again: after Lock, or when the server ended the
     * session ([expired]: a password reset elsewhere, a session revoked).
     */
    data class Locked(val email: String, val expired: Boolean = false) : SessionState

    /**
     * Signed in, the keys in memory and sealed by the keystore. [vault] is the decrypted vault as this version reads it.
     * [recoveryKey] is set right after sign-up until the person says they've saved it: shown once, kept nowhere.
     */
    data class Unlocked(val accountId: String, val email: String, val vault: TopicVault, val recoveryKey: String? = null) : SessionState
}
