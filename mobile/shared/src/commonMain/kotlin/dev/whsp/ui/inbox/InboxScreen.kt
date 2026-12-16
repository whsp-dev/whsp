package dev.whsp.ui.inbox

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.common.ListFocus
import dev.whsp.ui.common.formatDay
import dev.whsp.ui.common.formatTime
import dev.whsp.ui.common.localDay
import dev.whsp.ui.common.nameList
import dev.whsp.ui.common.statusBarScrim
import dev.whsp.ui.common.text
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.feedback.LiveStatus
import dev.whsp.ui.components.field.SearchField
import dev.whsp.ui.components.layout.columnGutter
import dev.whsp.ui.components.message.MessageRow
import dev.whsp.ui.components.message.SwipeActions
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.platform.rememberReducedMotion
import dev.whsp.ui.components.selection.FilterChip
import dev.whsp.ui.components.text.Footnote
import dev.whsp.ui.components.text.ListHeading
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.home_settings
import dev.whsp.ui.resources.inbox_day_today
import dev.whsp.ui.resources.inbox_day_yesterday
import dev.whsp.ui.resources.inbox_filter_high
import dev.whsp.ui.resources.inbox_filter_muted_chip
import dev.whsp.ui.resources.inbox_filter_unread
import dev.whsp.ui.resources.inbox_filters_label
import dev.whsp.ui.resources.inbox_history_end
import dev.whsp.ui.resources.inbox_list_heading
import dev.whsp.ui.resources.inbox_load_older
import dev.whsp.ui.resources.inbox_muted_note
import dev.whsp.ui.resources.inbox_opening_messages
import dev.whsp.ui.resources.inbox_search_hint
import dev.whsp.ui.resources.inbox_search_label
import dev.whsp.ui.resources.inbox_title
import dev.whsp.ui.resources.inbox_topic_gone
import dev.whsp.ui.resources.inbox_topics_gone
import dev.whsp.ui.resources.inbox_topics_gone_open
import dev.whsp.ui.resources.inbox_unmute
import dev.whsp.ui.resources.topics_title
import dev.whsp.ui.theme.WhspTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jetbrains.compose.resources.stringResource

// A far-off message's place while its plaintext is let go: about a two-line row's height.
private val SealedHeight = 96.dp

/**
 * The inbox (docs/MOBILE.md, A4): the live dot, the search, the filters, then the messages grouped by day, newest first, loading
 * older pages as the end comes near. A row opens the message on its own; swiped, it's deleted or marked read. With nothing to show,
 * it says where messages come from ([InboxEmptyState]). On its own on a wide window it keeps to the app's column, centred; beside
 * an open message ([selected]) it marks that message's row and leaves the cursor to the message's heading.
 */
@Composable
fun InboxScreen(
    uiState: InboxUiState,
    search: TextFieldState,
    nowMs: Long,
    onSettings: () -> Unit,
    onOpen: (String) -> Unit,
    onFilter: (InboxFilter) -> Unit,
    onVisible: (Int, Int) -> Unit,
    onLoadOlder: () -> Unit,
    onDelete: (String) -> Unit,
    onMarkRead: (String) -> Unit,
    onStopSearch: () -> Unit,
    onResumeSearch: () -> Unit,
    onTopics: (add: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onUnmute: () -> Unit = {},
    notificationAsk: NotificationAsk? = null,
    onTurnOnNotifications: () -> Unit = {},
    onNotNow: () -> Unit = {},
    onOpenDevices: () -> Unit = {},
    onHideDevicesFull: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    selected: String? = null,
    focus: ListFocus = remember { ListFocus() },
) {
    // A filter's rows replacing another's show at once: moving every row would only draw them over each other.
    var shownList by remember { mutableIntStateOf(uiState.list) }
    val animate = shownList == uiState.list
    SideEffect { shownList = uiState.list }
    val rowIndex = uiState.rows.withIndex().associate { (index, row) -> row.id to index }
    val latestIndex by rememberUpdatedState(rowIndex)
    val visible by rememberUpdatedState(onVisible)
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { latestIndex[it.key] } }
            .distinctUntilChanged()
            .collect { shown -> if (shown.isNotEmpty()) visible(shown.min(), shown.max()) }
    }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val gutter = columnGutter(maxWidth, WhspTheme.spacing.four)
        LazyColumn(
            Modifier.fillMaxSize().statusBarScrim().imePadding(),
            state = listState,
            contentPadding = PaddingValues(
                start = gutter,
                end = gutter,
                top = insets.calculateTopPadding() + WhspTheme.spacing.four,
                bottom = insets.calculateBottomPadding() + WhspTheme.spacing.four,
            ),
            verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three),
        ) {
            item(key = TOP) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Logo()
                    Spacer(Modifier.weight(1f))
                    Button(
                        stringResource(Res.string.topics_title),
                        onClick = { onTopics(false) },
                        variant = ButtonVariant.Ghost,
                        size = ButtonSize.Sm,
                    )
                    IconButton(Lucide.Settings, label = stringResource(Res.string.home_settings), onClick = onSettings)
                }
            }
            item(key = HEADING) { PageHeading(title = stringResource(Res.string.inbox_title), focus.heading(), cursor = selected == null) }
            // No room for this device: that card instead of asking, as a permission then would do nothing (design/devices.html, P7).
            val full = uiState.devicesFull
            when {
                full != null -> item(key = NOTIFICATIONS) { NoRoomCard(full, onOpenDevices, onHideDevicesFull) }
                notificationAsk != null -> item(key = NOTIFICATIONS) { NotificationCard(notificationAsk, onTurnOnNotifications, onNotNow) }
            }
            // Topics the server no longer carries: nothing sent to them arrives until they're removed (docs/PROTOCOL.md §3, Sync).
            if (uiState.goneTopics.isNotEmpty()) item(key = GONE) { TopicsGone(uiState.goneTopics) { onTopics(false) } }
            when (uiState.empty) {
                InboxEmpty.NoTopics -> item(key = EMPTY) { InboxEmptyState(uiState, onTopics) }
                else -> messages(
                    uiState, animate, search, nowMs, selected,
                    onOpen, onFilter, onLoadOlder, onDelete, onMarkRead, onStopSearch, onResumeSearch, onTopics, onUnmute, focus,
                )
            }
        }
    }
}

@Suppress("LongParameterList")
private fun LazyListScope.messages(
    uiState: InboxUiState,
    animate: Boolean,
    search: TextFieldState,
    nowMs: Long,
    selected: String?,
    onOpen: (String) -> Unit,
    onFilter: (InboxFilter) -> Unit,
    onLoadOlder: () -> Unit,
    onDelete: (String) -> Unit,
    onMarkRead: (String) -> Unit,
    onStopSearch: () -> Unit,
    onResumeSearch: () -> Unit,
    onTopics: (add: Boolean) -> Unit,
    onUnmute: () -> Unit,
    focus: ListFocus,
) {
    item(key = SEARCH) {
        SearchField(
            search,
            label = stringResource(Res.string.inbox_search_label),
            hint = stringResource(Res.string.inbox_search_hint, TAG_EXAMPLE),
        )
    }
    item(key = FILTERS) { Filters(uiState, onFilter) }
    item(key = COUNT) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val count = uiState.count.toString() + if (uiState.countMore) MORE else ""
            ListHeading(
                stringResource(Res.string.inbox_list_heading),
                Modifier.padding(end = WhspTheme.spacing.three),
                count = count,
            )
            LiveStatus(uiState.live)
        }
    }
    if (uiState.topicMuted) {
        item(key = MUTED_NOTE) {
            FormAlert(stringResource(Res.string.inbox_muted_note), tone = AlertTone.Muted) {
                Button(
                    stringResource(Res.string.inbox_unmute),
                    onClick = onUnmute,
                    variant = ButtonVariant.Secondary,
                    size = ButtonSize.Sm,
                    icon = Lucide.Bell,
                    busy = uiState.unmuting,
                )
            }
        }
        uiState.unmuteError?.let { error -> item(key = UNMUTE_ERROR) { FormAlert(error.text()) } }
    }
    uiState.deleteError?.let { error -> item(key = DELETE_ERROR) { FormAlert(error.text()) } }
    // Rows already on screen stay while the next filter's open; only a list with none yet says it's opening.
    val waiting = uiState.opening && uiState.rows.isEmpty()
    when {
        waiting -> item(key = OPENING) { Box(placement(animate)) { Busy(stringResource(Res.string.inbox_opening_messages)) } }
        uiState.empty != null -> item(key = EMPTY) { Box(placement(animate)) { InboxEmptyState(uiState, onTopics) } }
        else -> rows(uiState.rows, uiState.opening, animate, nowMs, selected, onOpen, onDelete, onMarkRead, focus)
    }
    if (uiState.searching) {
        item(key = FOOTER) { Box(placement(animate)) { SearchFooter(uiState, onStopSearch, onResumeSearch) } }
    } else if (uiState.loaded && !waiting && uiState.empty == null) {
        item(key = FOOTER) { Box(placement(animate)) { ListFooter(uiState, onLoadOlder) } }
    }
}

/** The messages by day; [stale] dims them while the next filter's rows take a while to open. */
@Suppress("LongParameterList")
private fun LazyListScope.rows(
    rows: List<InboxRow>,
    stale: Boolean,
    animate: Boolean,
    nowMs: Long,
    selected: String?,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onMarkRead: (String) -> Unit,
    focus: ListFocus,
) {
    var day: Long? = null
    rows.forEach { row ->
        val rowDay = localDay(row.createdAtMs)
        if (rowDay != day) {
            day = rowDay
            item(key = DAY + rowDay) { ListHeading(dayLabel(rowDay, row.createdAtMs, nowMs), placement(animate).padding(top = WhspTheme.spacing.three)) }
        }
        item(key = row.id) {
            val spec = if (rememberReducedMotion()) snap<Float>() else tween(DIM_MS)
            val alpha by animateFloatAsState(if (stale) STALE_ALPHA else 1f, spec, label = DIM_LABEL)
            val moving = placement(animate)
            when (row) {
                is InboxRow.Opened -> {
                    val message = row.message
                    SwipeActions(
                        onDelete = { onDelete(row.id) },
                        onMarkRead = if (message.read) null else ({ onMarkRead(row.id) }),
                        modifier = moving.alpha(alpha).then(focus.row(row.id)),
                    ) {
                        MessageRow(
                            topic = row.topicName,
                            priority = message.payload.priority,
                            title = message.payload.title,
                            body = message.payload.body,
                            time = formatTime(message.relay.createdAtMs),
                            unread = !message.read,
                            onClick = { onOpen(row.id) },
                            selected = row.id == selected,
                        )
                    }
                }
                is InboxRow.Sealed -> Box(moving.alpha(alpha).fillMaxWidth().height(SealedHeight).frame(WhspTheme.colors.border))
            }
        }
    }
}

/**
 * How an item moves when the list changes, if it should ([animate]): what stays slides to its place and what's new fades in, while
 * what's gone goes at once, so nothing is drawn over a row fading out. With less motion, items take their places at once.
 */
@Composable
private fun LazyItemScope.placement(animate: Boolean): Modifier =
    if (!animate || rememberReducedMotion()) Modifier else Modifier.animateItem(fadeOutSpec = null)

@Composable
private fun dayLabel(day: Long, ms: Long, nowMs: Long): String {
    val today = localDay(nowMs)
    return when (day) {
        today -> stringResource(Res.string.inbox_day_today)
        today - 1 -> stringResource(Res.string.inbox_day_yesterday)
        else -> formatDay(ms)
    }
}

/**
 * The filters, in a row that scrolls sideways: unread, high and up, then each unmuted topic and after them each muted one, dashed
 * with a bell-off (picked again, a topic is let go).
 */
@Composable
private fun Filters(uiState: InboxUiState, onFilter: (InboxFilter) -> Unit) {
    val filter = uiState.filter
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.inbox_filters_label), style = WhspTheme.type.label, color = WhspTheme.colors.fgMuted)
        FilterChip(stringResource(Res.string.inbox_filter_unread), filter.unreadOnly, { onFilter(filter.copy(unreadOnly = it)) })
        FilterChip(stringResource(Res.string.inbox_filter_high), filter.highOnly, { onFilter(filter.copy(highOnly = it)) })
        uiState.topics.forEach { topic ->
            FilterChip(
                topic.name,
                filter.topic == topic.id,
                { onFilter(filter.copy(topic = if (it) topic.id else null)) },
                muted = topic.muted,
                description = if (topic.muted) stringResource(Res.string.inbox_filter_muted_chip, topic.name) else null,
            )
        }
    }
}

/** The end of the list: the next page loading, why it couldn't with a way to try again, or the end of the history. */
@Composable
private fun ListFooter(uiState: InboxUiState, onLoadOlder: () -> Unit) {
    val error = uiState.olderError
    when {
        error != null -> {
            Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
                FormAlert(error.text())
                Button(stringResource(Res.string.inbox_load_older), onClick = onLoadOlder, variant = ButtonVariant.Secondary, size = ButtonSize.Sm)
            }
        }
        uiState.loadingOlder || uiState.more -> Busy(stringResource(Res.string.inbox_opening_messages))
        else -> Footnote(stringResource(Res.string.inbox_history_end), Lucide.History)
    }
}

private const val TOP = "top"
private const val STALE_ALPHA = 0.5f
private const val DIM_MS = 150
private const val DIM_LABEL = "stale"
private const val HEADING = "heading"
private const val NOTIFICATIONS = "notifications"
private const val GONE = "topics-gone"
private const val SEARCH = "search"
private const val FILTERS = "filters"
private const val COUNT = "count"
private const val DELETE_ERROR = "delete-error"
private const val MUTED_NOTE = "muted-note"
private const val UNMUTE_ERROR = "unmute-error"
private const val OPENING = "opening"
private const val EMPTY = "empty"
private const val FOOTER = "footer"
private const val DAY = "day-"
private const val MORE = "+"
private const val TAG_EXAMPLE = "#tag"

/** The alert naming the topics the server no longer carries, with the way to Topics, where they're deleted. */
@Composable
private fun TopicsGone(names: List<String>, onOpen: () -> Unit) {
    val list = nameList(names)
    val message = if (names.size == 1) stringResource(Res.string.inbox_topic_gone, list) else stringResource(Res.string.inbox_topics_gone, list)
    FormAlert(message, tone = AlertTone.Warning, icon = Lucide.CloudOff) {
        Button(
            stringResource(Res.string.inbox_topics_gone_open),
            onClick = onOpen,
            variant = ButtonVariant.Secondary,
            size = ButtonSize.Sm,
        )
    }
}
