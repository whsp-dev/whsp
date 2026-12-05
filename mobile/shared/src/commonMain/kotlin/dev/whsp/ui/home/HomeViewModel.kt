package dev.whsp.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The signed-in home: Lock and Sign out, both of which end here whatever the server says (the session forgets the keys first). */
class HomeViewModel(private val session: Session) : ViewModel() {
    private val busy = MutableStateFlow(false)

    val uiState: StateFlow<HomeUiState> =
        combine(session.state, busy) { state, working ->
            HomeUiState(email = (state as? SessionState.Unlocked)?.email.orEmpty(), busy = working)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    fun onLock() = act { session.lock() }

    fun onSignOut() = act { session.signOut() }

    private fun act(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                busy.value = false
            }
        }
    }
}
