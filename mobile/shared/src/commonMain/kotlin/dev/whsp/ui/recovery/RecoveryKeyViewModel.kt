package dev.whsp.ui.recovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.recovery_confirm_wrong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * The recovery key step (the web's `RecoveryKeyStep`): the key comes from the [session], which holds it only until the person
 * types its last characters back; then it's dropped and the app goes on. The app never writes it anywhere: on a phone a saved file
 * would stay on the phone, so the person copies it into a password manager or writes it down.
 */
class RecoveryKeyViewModel(private val session: Session) : ViewModel() {
    private val local = MutableStateFlow(RecoveryKeyUiState())

    val uiState: StateFlow<RecoveryKeyUiState> =
        combine(session.state, local) { state, mine ->
            val unlocked = state as? SessionState.Unlocked
            mine.copy(email = unlocked?.email.orEmpty(), recoveryKey = unlocked?.recoveryKey.orEmpty())
        }.stateIn(viewModelScope, SharingStarted.Eagerly, RecoveryKeyUiState())

    fun onConfirm(typed: String) {
        val key = uiState.value.recoveryKey
        if (key.isEmpty()) return
        if (!confirmsRecoveryKey(key, typed)) {
            local.update { it.copy(error = UiMessage(Res.string.recovery_confirm_wrong, listOf(CONFIRM_CHARS.toString()))) }
            return
        }
        session.recoveryKeySaved()
    }
}
