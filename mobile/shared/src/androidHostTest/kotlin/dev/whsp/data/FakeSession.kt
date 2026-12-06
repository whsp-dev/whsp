package dev.whsp.data

import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.TopicVault
import kotlinx.coroutines.flow.MutableStateFlow

/** A [Session] the ViewModel tests drive: [state] set by hand, and each call answered by what the test put in its slot. */
class FakeSession(initial: SessionState = SessionState.SignedOut()) : Session {
    override val state = MutableStateFlow(initial)

    var config: () -> ServerPublicConfig = { ServerPublicConfig(1, allowSignup = true, turnstileSiteKey = null) }
    var signInFails: Exception? = null
    var signUpFails: Exception? = null

    val signIns = mutableListOf<Pair<String, String>>()
    val signUps = mutableListOf<Triple<String, String, String?>>()
    var locks = 0
    var signOuts = 0
    var forgotEmail = 0
    var deleteFails: Exception? = null
    val deletes = mutableListOf<String>()

    var vaultRefreshes = 0

    /** What the vault becomes when it's fetched again: a topic made elsewhere. */
    var vaultOnRefresh: SessionState.Unlocked? = null

    override suspend fun config(): ServerPublicConfig = config.invoke()

    override suspend fun refreshVault() {
        vaultRefreshes++
        vaultOnRefresh?.let { state.value = it }
    }

    override suspend fun signUp(email: String, password: String, captchaToken: String?, onStep: (SignInStep) -> Unit) {
        signUps += Triple(email, password, captchaToken)
        onStep(SignInStep.DerivingKeys)
        signUpFails?.let { throw it }
        state.value = unlocked(email, recoveryKey = RECOVERY_KEY)
    }

    override fun recoveryKeySaved() {
        val current = state.value as? SessionState.Unlocked ?: return
        state.value = current.copy(recoveryKey = null)
    }

    override suspend fun signIn(email: String, password: String, onStep: (SignInStep) -> Unit) {
        signIns += email to password
        onStep(SignInStep.DerivingKeys)
        signInFails?.let { throw it }
        state.value = unlocked(email)
    }

    override suspend fun lock() {
        locks++
        (state.value as? SessionState.Unlocked)?.let { state.value = SessionState.Locked(it.email) }
    }

    override suspend fun signOut() {
        signOuts++
        state.value = SessionState.SignedOut()
    }

    override suspend fun deleteAccount(password: String) {
        deletes += password
        deleteFails?.let { throw it }
        state.value = SessionState.SignedOut(deleted = true)
    }

    override suspend fun forgetEmail() {
        forgotEmail++
        state.value = SessionState.SignedOut()
    }

    companion object {
        const val RECOVERY_KEY = "whsp_rec_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA123456"

        fun unlocked(email: String, recoveryKey: String? = null) =
            SessionState.Unlocked("acct_test", email, TopicVault(updatedAtMs = 0, topics = emptyList()), recoveryKey)
    }
}
