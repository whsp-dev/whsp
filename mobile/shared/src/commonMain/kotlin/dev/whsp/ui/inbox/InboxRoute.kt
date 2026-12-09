package dev.whsp.ui.inbox

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.whsp.data.AppSettings
import dev.whsp.data.InboxShown
import dev.whsp.data.InboxVisibility
import dev.whsp.data.searchTerms
import dev.whsp.ui.changes.WhatsNew
import dev.whsp.ui.changes.WhatsNewSheet
import dev.whsp.ui.common.DeletedHere
import dev.whsp.ui.common.rememberListFocus
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

/**
 * The inbox with its [InboxViewModel]; [onTopics] opens Topics, its Add sheet up when asked. [selected] is the message open beside
 * it on a wide window, if any. While it's on screen it tells [visibility] what it shows (its filters and search), so those
 * messages arrive here rather than as notifications. After an update, What's new pops up over it once ([onChanges] opens the
 * whole list).
 */
@Composable
fun InboxRoute(
    onSettings: () -> Unit,
    onTopics: (add: Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onChanges: () -> Unit,
    onDevices: () -> Unit,
    modifier: Modifier = Modifier,
    selected: String? = null,
    viewModel: InboxViewModel = koinViewModel(),
    settings: AppSettings = koinInject(),
    visibility: InboxVisibility = koinInject(),
    whatsNew: WhatsNew = koinInject(),
    deletedHere: DeletedHere = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val owner = remember { Any() }
    val shown = InboxShown(uiState.filter.cache, searchTerms(uiState.query))
    LifecycleStartEffect(visibility, shown) {
        visibility.show(owner, shown)
        onStopOrDispose { visibility.hide(owner) }
    }
    val search = rememberTextFieldState(uiState.query)
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.collect(viewModel::onQuery) }
    val now = remember { Clock.System.now().toEpochMilliseconds() }
    val notifications = rememberNotificationPrompt(settings)
    InboxScreen(
        uiState = uiState,
        focus = rememberListFocus(uiState.rows.map { it.id }, deletedHere),
        search = search,
        nowMs = now,
        onSettings = onSettings,
        onOpen = { id ->
            viewModel.onOpen(id)
            onOpen(id)
        },
        onFilter = viewModel::onFilter,
        onVisible = viewModel::onVisible,
        onLoadOlder = viewModel::onLoadOlder,
        onDelete = viewModel::onDelete,
        onMarkRead = viewModel::onMarkRead,
        onStopSearch = viewModel::onStopSearch,
        onResumeSearch = viewModel::onResumeSearch,
        onTopics = onTopics,
        modifier = modifier,
        onUnmute = viewModel::onUnmute,
        selected = selected,
        notificationAsk = notifications.ask,
        onTurnOnNotifications = notifications::turnOn,
        onNotNow = settings::hideNotificationsCard,
        onOpenDevices = onDevices,
        onHideDevicesFull = viewModel::onHideDevicesFull,
    )
    val seen by whatsNew.seen.collectAsStateWithLifecycle()
    WhatsNewSheet(
        popup = whatsNew.popup(seen),
        onDismiss = whatsNew::markSeen,
        onSeeAll = {
            whatsNew.markSeen()
            onChanges()
        },
    )
}
