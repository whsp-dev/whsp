package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.whsp.ui.components.feedback.LiveState
import dev.whsp.ui.components.feedback.LiveStatus
import dev.whsp.ui.components.field.SearchField
import dev.whsp.ui.components.message.MessageRow
import dev.whsp.ui.components.message.SwipeActions
import dev.whsp.ui.components.selection.FilterChip
import dev.whsp.ui.components.text.ListHeading
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.inbox_day_today
import dev.whsp.ui.resources.inbox_filter_high
import dev.whsp.ui.resources.inbox_filter_muted_chip
import dev.whsp.ui.resources.inbox_filter_unread
import dev.whsp.ui.resources.inbox_list_heading
import dev.whsp.ui.resources.inbox_search_hint
import dev.whsp.ui.resources.inbox_search_label
import dev.whsp.ui.resources.sample_inbox_count
import dev.whsp.ui.resources.sample_inbox_tag
import dev.whsp.ui.resources.sample_message_backup_body
import dev.whsp.ui.resources.sample_message_backup_time
import dev.whsp.ui.resources.sample_message_backup_title
import dev.whsp.ui.resources.sample_message_backups
import dev.whsp.ui.resources.sample_message_disk_body
import dev.whsp.ui.resources.sample_message_disk_time
import dev.whsp.ui.resources.sample_message_nas
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun InboxParts() {
    var unread by remember { mutableStateOf(true) }
    var high by remember { mutableStateOf(false) }
    var mutedPicked by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
            LiveStatus(LiveState.Live)
            LiveStatus(LiveState.Waiting)
            LiveStatus(LiveState.Connecting)
            LiveStatus(LiveState.Reconnecting)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
            FilterChip(stringResource(Res.string.inbox_filter_unread), unread, { unread = it })
            FilterChip(stringResource(Res.string.inbox_filter_high), high, { high = it })
            FilterChip(stringResource(Res.string.sample_message_backups), selected = false, onSelectedChange = {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
            val nas = stringResource(Res.string.sample_message_nas)
            FilterChip(nas, mutedPicked, { mutedPicked = it }, muted = true, description = stringResource(Res.string.inbox_filter_muted_chip, nas))
        }
        SearchField(
            rememberTextFieldState(),
            label = stringResource(Res.string.inbox_search_label),
            hint = stringResource(Res.string.inbox_search_hint, stringResource(Res.string.sample_inbox_tag)),
        )
        ListHeading(stringResource(Res.string.inbox_list_heading), count = stringResource(Res.string.sample_inbox_count))
        ListHeading(stringResource(Res.string.inbox_day_today))
        SwipeActions(onDelete = {}, onMarkRead = {}) {
            MessageRow(
                topic = stringResource(Res.string.sample_message_backups),
                priority = 3,
                title = stringResource(Res.string.sample_message_backup_title),
                body = stringResource(Res.string.sample_message_backup_body),
                time = stringResource(Res.string.sample_message_backup_time),
                unread = true,
                onClick = {},
            )
        }
        MessageRow(
            topic = stringResource(Res.string.sample_message_nas),
            priority = 5,
            title = null,
            body = stringResource(Res.string.sample_message_disk_body),
            time = stringResource(Res.string.sample_message_disk_time),
            unread = false,
            onClick = {},
        )
        // Open beside the list on a wide window.
        MessageRow(
            topic = stringResource(Res.string.sample_message_nas),
            priority = 5,
            title = null,
            body = stringResource(Res.string.sample_message_disk_body),
            time = stringResource(Res.string.sample_message_disk_time),
            unread = false,
            onClick = {},
            selected = true,
        )
    }
}
