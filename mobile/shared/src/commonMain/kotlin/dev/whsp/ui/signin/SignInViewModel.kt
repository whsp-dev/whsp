package dev.whsp.ui.signin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.atLeast
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sign_in_email_required
import dev.whsp.ui.resources.sign_in_password_required
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Signs in or unlocks through [session], as the web's sign-in page does: the password becomes keys here, with each step shown.
 * The fields' text stays in the screen; nothing here outlives the process, as nothing on this screen should.
 */
class SignInViewModel(private val session: Session, private val minBusyMs: Long = MIN_BUSY_MS) : ViewModel() {
    private val local = MutableStateFlow(SignInUiState())

    val uiState: StateFlow<SignInUiState> =
        combine(session.state, local) { state, mine ->
            mine.copy(
                lockedEmail = (state as? SessionState.Locked)?.email,
                expired = (state as? SessionState.Locked)?.expired == true,
                deleted = (state as? SessionState.SignedOut)?.deleted == true,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SignInUiState())

    fun onSubmit(email: String, password: String) {
        if (local.value.busy) return
        val account = uiState.value.lockedEmail ?: email.trim()
        val missing = when {
            account.isEmpty() -> UiMessage(Res.string.sign_in_email_required)
            password.isEmpty() -> UiMessage(Res.string.sign_in_password_required)
            else -> null
        }
        if (missing != null) {
            local.update { it.copy(error = missing) }
            return
        }
        local.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                atLeast(minBusyMs) { session.signIn(account, password) { step -> local.update { it.copy(step = step) } } }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Every failure is the person's to read: a refusal, no connection, a vault that won't open.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                local.update { it.copy(error = errorMessage(e, Doing.SignIn)) }
            } finally {
                local.update { it.copy(step = null) }
            }
        }
    }

    /** Not you? Forget the remembered email and sign in as someone else. */
    fun onSwitchAccount() {
        local.update { SignInUiState() }
        viewModelScope.launch { session.forgetEmail() }
    }
}
