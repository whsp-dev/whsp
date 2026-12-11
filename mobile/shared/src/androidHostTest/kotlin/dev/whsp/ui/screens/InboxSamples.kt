package dev.whsp.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import dev.whsp.data.OpenedMessage
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.text
import dev.whsp.ui.components.feedback.LiveState
import dev.whsp.ui.components.overlay.ConfirmActions
import dev.whsp.ui.components.overlay.DialogPanelContent
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.inbox.InboxEmpty
import dev.whsp.ui.inbox.InboxFilter
import dev.whsp.ui.inbox.InboxRow
import dev.whsp.ui.inbox.InboxScreen
import dev.whsp.ui.inbox.InboxTopic
import dev.whsp.ui.inbox.InboxUiState
import dev.whsp.ui.inbox.NotificationAsk
import dev.whsp.ui.inbox.SearchProgress
import dev.whsp.ui.inbox.SearchState
import dev.whsp.ui.message.MessageScreen
import dev.whsp.ui.message.MessageUiState
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.message_delete_confirm
import dev.whsp.ui.resources.message_delete_keep
import dev.whsp.ui.resources.message_delete_text
import dev.whsp.ui.resources.message_delete_title
import org.jetbrains.compose.resources.stringResource

// 2026-12-06 12:00 UTC: the screenshots run in UTC, so today and yesterday fall where they should.
internal const val NOW = 1_796_558_400_000L
private const val HOUR = 3_600_000L

private val topics = listOf(InboxTopic("t1", "backups"), InboxTopic("t2", "nas"), InboxTopic("t3", "ci"))

private fun opened(seq: Long, topic: String, at: Long, payload: NotificationPayload, read: Boolean) =
    OpenedMessage(RelayMessage("m$seq", topic, 1, "sealed", at, payload.priority, seq), payload, read)

private val deploy =
    opened(
        4,
        "t3",
        NOW - HOUR / 3,
        NotificationPayload(
            title = "Deploy failed",
            body = "main: 3 tests failed in auth/session. The previous release is still serving.",
            priority = 4,
            tags = listOf("deploy", "ci"),
            clickUrl = "https://example.com/ci/runs/812",
            actions = listOf(NotificationAction("Open run", "https://example.com/ci/runs/812")),
        ),
        read = false,
    )
private val backup =
    opened(3, "t1", NOW - 2 * HOUR - HOUR / 3, NotificationPayload("Backup finished", "nas-01: 412 GB in 38 min.\nNext run at 02:00."), read = false)
private val disk = opened(2, "t2", NOW - 13 * HOUR, NotificationPayload(body = "Disk /dev/sda1 is 97% full", priority = 5), read = true)
private val digest = opened(1, "t1", NOW - 74 * HOUR, NotificationPayload(body = "Weekly digest is ready", priority = 2), read = true)
private val weekly =
    opened(
        5,
        "t4",
        NOW - 26 * HOUR,
        NotificationPayload("This week", "14 alerts, 2 failed backups, 1 certificate to renew by Friday.", priority = 2),
        read = false,
    )
private val names = mapOf("t1" to "backups", "t2" to "nas", "t3" to "ci", "t4" to "digest")

private fun row(message: OpenedMessage) = InboxRow.Opened(message, names.getValue(message.topicId))

internal val inboxList =
    InboxUiState(topics = topics, rows = listOf(deploy, backup, disk, digest).map(::row), count = 4, loaded = true, live = LiveState.Live)
internal val inboxEmpty = InboxUiState(topics = topics, loaded = true, live = LiveState.Live, empty = InboxEmpty.NoMessages)
internal val inboxMuted =
    InboxUiState(
        topics = topics + InboxTopic("t4", "digest", muted = true),
        filter = InboxFilter(topic = "t4"),
        rows = listOf(row(weekly)),
        count = 1,
        loaded = true,
        live = LiveState.Live,
    )
internal val inboxAllMuted =
    InboxUiState(topics = topics.map { it.copy(muted = true) }, loaded = true, live = LiveState.Live, empty = InboxEmpty.AllMuted)
internal val inboxNoTopics = InboxUiState(loaded = true, empty = InboxEmpty.NoTopics)
internal val inboxSearch =
    InboxUiState(
        topics = topics,
        query = "deploy",
        rows = listOf(row(deploy)),
        count = 1,
        loaded = true,
        live = LiveState.Reconnecting,
        search = SearchProgress(SearchState.Done, 4, NOW - 74 * HOUR),
    )
internal val inboxSearchPaused =
    inboxSearch.copy(live = LiveState.Live, search = SearchProgress(SearchState.Paused, 1240, NOW - 74 * HOUR))
internal val messageOpen = MessageUiState(message = deploy.copy(read = true), topicName = "ci")
internal val messageGone = MessageUiState(gone = true)
internal val messageWebhook = MessageUiState(
    message = opened(
        6,
        "t5",
        NOW - HOUR,
        NotificationPayload("Front door opened", "Opened at 21:04, nobody home.", priority = 4, via = NotificationPayload.VIA_WEBHOOK),
        read = true,
    ),
    topicName = "front-door",
)
internal val messageUntitled = MessageUiState(message = disk, topicName = "nas")
internal val messageDeleting = messageOpen.copy(deleting = true)
internal val messageRefused = messageOpen.copy(error = UiMessage(Res.string.error_unreachable))

@Composable
internal fun Inbox(state: InboxUiState, notificationAsk: NotificationAsk? = null, selected: String? = null) = InboxScreen(
    uiState = state,
    search = rememberTextFieldState(state.query),
    nowMs = NOW,
    onSettings = {},
    onOpen = {},
    onFilter = {},
    onVisible = { _, _ -> },
    onLoadOlder = {},
    onDelete = {},
    onMarkRead = {},
    onStopSearch = {},
    onResumeSearch = {},
    onTopics = {},
    notificationAsk = notificationAsk,
    selected = selected,
)

@Composable
internal fun Message(state: MessageUiState, besideList: Boolean = false) = MessageScreen(state, onBack = {}, onDelete = {}, besideList = besideList)

/** Delete asks first, over the message: asking, deleting, or refused ([state]'s `deleting` and `error`). */
@Composable
internal fun MessageConfirm(state: MessageUiState) = OverDialog({ Message(messageOpen) }) {
    DialogPanelContent(
        title = stringResource(Res.string.message_delete_title),
        text = stringResource(Res.string.message_delete_text),
        modifier = Modifier.padding(16.dp),
        error = state.error?.text(),
    ) {
        ConfirmActions(
            keep = stringResource(Res.string.message_delete_keep),
            confirm = stringResource(Res.string.message_delete_confirm),
            icon = Lucide.Trash2,
            busy = state.deleting,
            onConfirm = {},
            onKeep = {},
        )
    }
}
