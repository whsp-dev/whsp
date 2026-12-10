package dev.whsp.ui.settings

import androidx.compose.runtime.Immutable
import dev.whsp.data.DeviceList
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.theme.ThemeChoice

/**
 * Settings: who is signed in, the [server] the app talks to (its host), the [theme] picked, the app's [version] and whether What's
 * new has releases not yet seen ([changesUnseen]), and Lock or Sign out under way. [devices] is the account's device list once read,
 * at [nowMs]; [noRoom] says the server refused this device for want of room, so Notifications offers to replace one ([replacing],
 * and why that failed, [replaceError]). [plan] is the account's plan and its limits once read (null until then, or when it couldn't
 * be, or for a Free plan on a server that sells nothing: the section isn't shown).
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
    val plan: PlanItem? = null,
)

/**
 * The account's plan as Settings shows it, never a price (the stores' rules): Pro or Free, for Pro the end of the period paid for
 * ([endsAtMs], null when it has none) and whether it [renews] then, or that the server gives it ([granted], with no date), and what
 * it uses of its caps: topics, and messages today when the plan caps them ([maxDailyMessageCount]).
 */
@Immutable
data class PlanItem(
    val pro: Boolean,
    val topicCount: Int,
    val maxTopicCount: Int,
    val todayMessageCount: Int,
    val maxDailyMessageCount: Int? = null,
    val endsAtMs: Long? = null,
    val renews: Boolean = false,
    val granted: Boolean = false,
)
