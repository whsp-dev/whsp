package dev.whsp.ui.settings

import androidx.compose.runtime.Immutable
import dev.whsp.data.DeviceList
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.theme.ThemeChoice

/**
 * Settings: who is signed in, the [server] the app talks to (its host), the [theme] picked, the app's [version] and whether What's
 * new has releases not yet seen ([changesUnseen]), and Lock or Sign out under way. [devices] is the account's device list once read,
 * at [nowMs]; [noRoom] says the server refused this device for want of room, so Notifications offers to replace one ([replacing],
 * and why that failed, [replaceError]).
 */
@Immutable
data class SettingsUiState(
    val email: String = "",
    val server: String = "",
    val theme: ThemeChoice = ThemeChoice.System,
    val version: String = "",
    val changesUnseen: Boolean = false,
    val busy: Boolean = false,
    val devices: DeviceList? = null,
    val nowMs: Long = 0,
    val noRoom: Boolean = false,
    val replacing: String? = null,
    val replaceError: UiMessage? = null,
)
