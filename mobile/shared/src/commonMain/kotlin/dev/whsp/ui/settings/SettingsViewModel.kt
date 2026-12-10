package dev.whsp.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.core.AccountPlan
import dev.whsp.core.AccountStatus
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.Devices
import dev.whsp.data.Plan
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import dev.whsp.data.WakeUps
import dev.whsp.ui.changes.WhatsNew
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.theme.ThemeChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * Settings (docs/MOBILE.md, A7): the theme, saved on this phone and followed at once, and Lock and Sign out, both of which end
 * here whatever the server says (the session forgets the keys first). The Devices row counts the account's devices, read as it
 * opens and again whenever this device's registration goes through or is refused; when there was no room for this device,
 * Replace frees one for it (design/devices.html, P5). The account's plan and its limits are read as it opens and again each time
 * it comes back to the front (a plan paid for on the web meanwhile); when they can't be, the section stays as it was, hidden at
 * first. A Free plan on a server that sells nothing (no `upgrade_monthly_url` in its `/v1/config`, a server of one's own) isn't
 * shown: there's no other plan there to tell it from.
 */
class SettingsViewModel(
    private val session: Session,
    private val settings: AppSettings,
    config: AppConfig,
    whatsNew: WhatsNew,
    private val devices: Devices,
    wakeUps: WakeUps,
    private val plan: Plan,
    private val clock: Clock = Clock.System,
) : ViewModel() {
    private val busy = MutableStateFlow(false)
    private val planItem = MutableStateFlow<PlanItem?>(null)
    private val replace = MutableStateFlow(Replace())
    private val server = config.server.http.substringAfter("://")

    // Whether the server sells Pro, once its config was read; and whether the screen has come to the front yet (the first time,
    // init has just read the plan).
    private var sells: Boolean? = null
    private var shown = false

    private val base = combine(session.state, settings.theme, busy, whatsNew.seen) { state, theme, working, seen ->
        SettingsUiState(
            email = (state as? SessionState.Unlocked)?.email.orEmpty(),
            server = server,
            theme = theme,
            version = config.version,
            changesUnseen = whatsNew.unseen(seen).isNotEmpty(),
            busy = working,
        )
    }

    val uiState: StateFlow<SettingsUiState> =
        combine(base, devices.list, wakeUps.refusal, replace, planItem) { state, list, refusal, replacing, planned ->
            state.copy(
                plan = planned,
                devices = list,
                nowMs = clock.now().toEpochMilliseconds(),
                noRoom = refusal?.code == ErrorCode.DEVICE_LIMIT,
                replacing = replacing.id,
                replaceError = replacing.error,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState(server = server, theme = settings.theme.value, version = config.version))

    init {
        viewModelScope.launch { wakeUps.refusal.collect { refreshDevices() } }
        viewModelScope.launch { readPlan() }
    }

    /** The screen came to the front: the plan is read again, after the first time, which init has just done. */
    fun onShown() {
        if (!shown) {
            shown = true
            return
        }
        viewModelScope.launch { readPlan() }
    }

    fun onTheme(choice: ThemeChoice) = settings.setTheme(choice)

    fun onLock() = act { session.lock() }

    fun onSignOut() = act { session.signOut() }

    /** Frees device [id]'s place for this one (the no-room sheet): it's signed out there, and this device registers again. */
    fun onReplace(id: String) {
        if (replace.value.id != null) return
        replace.value = Replace(id)
        viewModelScope.launch {
            replace.value = try {
                devices.replace(id)
                Replace()
            } catch (e: CancellationException) {
                throw e
            } catch (
                // No connection or the server's refusal: said in the sheet, which stays open to try again.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Replace(error = errorMessage(e, Doing.RemoveDevice))
            }
        }
    }

    private suspend fun refreshDevices() {
        try {
            devices.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Only the row's count waits on it: without the list the row shows no count, and the screen says why when opened.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.i { "the device list wasn't read for Settings (${e::class.simpleName})" }
        }
    }

    private suspend fun readPlan() {
        try {
            val status = plan.read()
            planItem.value = status?.takeIf { it.plan == AccountPlan.PRO || sells() }?.item(clock.now().toEpochMilliseconds())
        } catch (e: CancellationException) {
            throw e
        } catch (
            // No connection, a refusal or an older server: the plan's section is left out, and the rest of Settings works.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.i { "the plan wasn't read for Settings (${e::class.simpleName})" }
        }
    }

    private suspend fun sells(): Boolean = sells ?: (session.config().upgradeMonthlyUrl != null).also { sells = it }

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

    /** The device being replaced to make room, or why that failed. */
    private data class Replace(val id: String? = null, val error: UiMessage? = null)

    private companion object {
        val log = WhspLog.logger(LogTag.UI)
    }
}

/**
 * The plan as Settings shows it at [nowMs]: any plan but Pro reads Free, and only Pro has a period paid for. A period already over
 * (the server's few days of grace while a renewal's payment goes through) has no date to show: it isn't one to come. Pro the
 * server gives has none either: it lasts as long as the server gives it.
 */
private fun AccountStatus.item(nowMs: Long): PlanItem {
    val pro = plan == AccountPlan.PRO
    val granted = pro && planGranted
    return PlanItem(
        pro = pro,
        topicCount = topicCount,
        maxTopicCount = maxTopicCount,
        todayMessageCount = todayMessageCount,
        maxDailyMessageCount = maxDailyMessageCount,
        endsAtMs = planEndsAtMs?.takeIf { pro && !granted && it > nowMs },
        renews = renews,
        granted = granted,
    )
}
