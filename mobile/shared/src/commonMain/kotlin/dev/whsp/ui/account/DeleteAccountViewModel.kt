package dev.whsp.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.WhspLog
import dev.whsp.core.AccountPlan
import dev.whsp.data.Plan
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.atLeast
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.resources.Res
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
 * Deleting the account, as the web's Account page does (docs/MOBILE.md, A7): the password again, then the session deletes it on
 * the server and forgets everything here, and the app goes back to sign-in, which says so. The account's [plan] is read as it
 * opens: a Pro subscription that renews is said first, as deleting the account leaves it to be cancelled where it was bought.
 */
class DeleteAccountViewModel(private val session: Session, private val plan: Plan, private val minBusyMs: Long = MIN_BUSY_MS) : ViewModel() {
    private val local = MutableStateFlow(DeleteAccountUiState())

    init {
        viewModelScope.launch { readPlan() }
    }

    private suspend fun readPlan() {
        try {
            val status = plan.refresh() ?: return
            val renews = status.plan == AccountPlan.PRO && status.renews
            local.update { it.copy(renews = renews) }
        } catch (e: CancellationException) {
            throw e
        } catch (
            // No connection or an older server: no warning, and deleting works as before.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.i { "the plan wasn't read before deleting the account (${e::class.simpleName})" }
        }
    }

    val uiState: StateFlow<DeleteAccountUiState> =
        combine(session.state, local) { state, mine -> mine.copy(email = (state as? SessionState.Unlocked)?.email.orEmpty()) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, DeleteAccountUiState())

    fun onDelete(password: String) {
        if (local.value.busy) return
        if (password.isEmpty()) {
            local.update { it.copy(passwordError = UiMessage(Res.string.sign_in_password_required), error = null) }
            return
        }
        local.update { it.copy(busy = true, passwordError = null, error = null) }
        viewModelScope.launch {
            try {
                atLeast(minBusyMs) { session.deleteAccount(password) }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Every failure is the person's to read: a wrong password, no connection, the server's refusal.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                val message = errorMessage(e, Doing.DeleteAccount)
                // A wrong password is about the field; anything else, about the form.
                val wrongPassword = e is ServerRefusal && e.code == ErrorCode.INVALID_CREDENTIALS
                local.update { if (wrongPassword) it.copy(passwordError = message) else it.copy(error = message) }
            } finally {
                local.update { it.copy(busy = false) }
            }
        }
    }

    private companion object {
        val log = WhspLog.logger(LogTag.UI)
    }
}
