package dev.whsp.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The signed-in home until the inbox (A4): who is signed in. Lock and Sign out are in Settings. */
class HomeViewModel(session: Session) : ViewModel() {
    val uiState: StateFlow<HomeUiState> =
        session.state
            .map { HomeUiState(email = (it as? SessionState.Unlocked)?.email.orEmpty()) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())
}
