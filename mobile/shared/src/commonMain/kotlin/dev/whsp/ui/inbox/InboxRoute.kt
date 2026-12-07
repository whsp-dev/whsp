package dev.whsp.ui.inbox

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.whsp.data.AppSettings
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

/** The inbox with its [InboxViewModel]; [onTopics] opens Topics, its Add sheet up when asked. [selected] is the message open beside it on a wide window, if any. */
@Composable
fun InboxRoute(
    onSettings: () -> Unit,
    onTopics: (add: Boolean) -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    selected: String? = null,
    viewModel: InboxViewModel = koinViewModel(),
    settings: AppSettings = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val search = rememberTextFieldState(uiState.query)
    LaunchedEffect(search) { snapshotFlow { search.text.toString() }.collect(viewModel::onQuery) }
    val now = remember { Clock.System.now().toEpochMilliseconds() }
    val notifications = rememberNotificationPrompt(settings)
    InboxScreen(
        uiState = uiState,
        search = search,
        nowMs = now,
        onSettings = onSettings,
        onOpen = onOpen,
        onFilter = viewModel::onFilter,
        onVisible = viewModel::onVisible,
        onLoadOlder = viewModel::onLoadOlder,
        onDelete = viewModel::onDelete,
        onMarkRead = viewModel::onMarkRead,
        onStopSearch = viewModel::onStopSearch,
        onResumeSearch = viewModel::onResumeSearch,
        onTopics = onTopics,
        modifier = modifier,
        selected = selected,
        notificationAsk = notifications.ask,
        onTurnOnNotifications = notifications::turnOn,
        onNotNow = settings::hideNotificationsCard,
    )
}
