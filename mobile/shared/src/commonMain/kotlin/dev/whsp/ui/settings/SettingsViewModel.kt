package dev.whsp.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import dev.whsp.ui.changes.WhatsNew
import dev.whsp.ui.theme.ThemeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Settings (docs/MOBILE.md, A7): the theme, saved on this phone and followed at once, and Lock and Sign out, both of which end
 * here whatever the server says (the session forgets the keys first).
 */
class SettingsViewModel(private val session: Session, private val settings: AppSettings, config: AppConfig, whatsNew: WhatsNew) : ViewModel() {
    private val busy = MutableStateFlow(false)
    private val server = config.server.http.substringAfter("://")

    val uiState: StateFlow<SettingsUiState> =
        combine(session.state, settings.theme, busy, whatsNew.seen) { state, theme, working, seen ->
            SettingsUiState(
                email = (state as? SessionState.Unlocked)?.email.orEmpty(),
                server = server,
                theme = theme,
                version = config.version,
                changesUnseen = whatsNew.unseen(seen).isNotEmpty(),
                busy = working,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState(server = server, theme = settings.theme.value, version = config.version))

    fun onTheme(choice: ThemeChoice) = settings.setTheme(choice)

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
