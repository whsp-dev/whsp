package dev.whsp.ui.settings

import androidx.compose.runtime.Immutable
import dev.whsp.ui.theme.ThemeChoice

/** Settings: who is signed in, the [server] the app talks to (its host), the [theme] picked, the app's [version] and whether What's new has releases not yet seen ([changesUnseen]), and Lock or Sign out under way. */
@Immutable
data class SettingsUiState(
    val email: String = "",
    val server: String = "",
    val theme: ThemeChoice = ThemeChoice.System,
    val version: String = "",
    val changesUnseen: Boolean = false,
    val busy: Boolean = false,
)
