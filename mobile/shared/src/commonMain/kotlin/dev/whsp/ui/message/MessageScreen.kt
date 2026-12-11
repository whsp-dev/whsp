package dev.whsp.ui.message

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.whsp.core.NotificationPayload
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDateTime
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.layout.ColumnMax
import dev.whsp.ui.components.message.MessageAction
import dev.whsp.ui.components.message.MessageDetail
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.overlay.ConfirmDialog
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_delete
import dev.whsp.ui.resources.message_delete_confirm
import dev.whsp.ui.resources.message_delete_keep
import dev.whsp.ui.resources.message_delete_text
import dev.whsp.ui.resources.message_delete_title
import dev.whsp.ui.resources.message_gone_body
import dev.whsp.ui.resources.message_gone_title
import org.jetbrains.compose.resources.stringResource

/**
 * One message on its own, whole, as its sender wrote it ([MessageDetail]): Delete at the end of the back bar, which asks first
 * ([MessageDeleteConfirm]), then the message as a page. A message that's gone says so. [besideList], it's
 * open next to the inbox on a wide window: no back arrow (there's nowhere to go back to), and the page fills its pane.
 */
@Composable
fun MessageScreen(
    uiState: MessageUiState,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    besideList: Boolean = false,
    onConfirmDelete: () -> Unit = {},
    onKeep: () -> Unit = {},
) {
    val message = uiState.message
    ScreenColumn(modifier, maxWidth = if (besideList) Dp.Unspecified else ColumnMax) {
        BackBar(onBack = onBack.takeUnless { besideList }) {
            if (message != null) IconButton(Lucide.Trash2, label = stringResource(Res.string.message_delete), onClick = onDelete)
        }
        when {
            uiState.gone -> EmptyState(stringResource(Res.string.message_gone_title), text = stringResource(Res.string.message_gone_body))
            message != null -> {
                val payload = message.payload
                MessageDetail(
                    topic = uiState.topicName,
                    priority = payload.priority,
                    title = payload.title,
                    body = payload.body,
                    time = formatDateTime(message.relay.createdAtMs),
                    tags = payload.tags,
                    clickUrl = payload.clickUrl,
                    actions = payload.actions.map { MessageAction(it.label, it.url) },
                    byWebhook = payload.via == NotificationPayload.VIA_WEBHOOK,
                    expires = message.relay.expiresAtMs?.let { formatDateTime(it) },
                )
            }
        }
    }
    MessageDeleteConfirm(uiState, onConfirmDelete, onKeep)
}

/**
 * Delete asks first, as a topic's does: that it goes everywhere and can't come back. Its Delete message spins while it goes; a
 * refusal is said in it.
 */
@Composable
internal fun MessageDeleteConfirm(uiState: MessageUiState, onConfirmDelete: () -> Unit, onKeep: () -> Unit) {
    ConfirmDialog(
        visible = uiState.confirmingDelete,
        title = stringResource(Res.string.message_delete_title),
        text = stringResource(Res.string.message_delete_text),
        keep = stringResource(Res.string.message_delete_keep),
        confirm = stringResource(Res.string.message_delete_confirm),
        icon = Lucide.Trash2,
        busy = uiState.deleting,
        onConfirm = onConfirmDelete,
        onKeep = onKeep,
        error = uiState.error?.text(),
    )
}
