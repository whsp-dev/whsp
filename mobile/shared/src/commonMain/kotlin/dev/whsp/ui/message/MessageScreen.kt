package dev.whsp.ui.message

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import dev.whsp.core.NotificationPayload
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDateTime
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.components.button.IconButtonSize
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.feedback.Spinner
import dev.whsp.ui.components.layout.ColumnMax
import dev.whsp.ui.components.message.MessageAction
import dev.whsp.ui.components.message.MessageDetail
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_delete
import dev.whsp.ui.resources.message_deleting
import dev.whsp.ui.resources.message_gone_body
import dev.whsp.ui.resources.message_gone_title
import org.jetbrains.compose.resources.stringResource

/**
 * One message on its own, whole, as its sender wrote it ([MessageDetail]): Delete at the end of the back bar (a spinner while it
 * runs, the reason under the bar if it's refused), then the message as a page. A message that's gone says so. [besideList], it's
 * open next to the inbox on a wide window: no back arrow (there's nowhere to go back to), and the page fills its pane.
 */
@Composable
fun MessageScreen(uiState: MessageUiState, onBack: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier, besideList: Boolean = false) {
    val message = uiState.message
    ScreenColumn(modifier, maxWidth = if (besideList) Dp.Unspecified else ColumnMax) {
        BackBar(onBack = onBack.takeUnless { besideList }) {
            if (message != null) DeleteButton(deleting = uiState.deleting, onDelete = onDelete)
        }
        FormAlert(uiState.error?.text())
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
                )
            }
        }
    }
}

@Composable
private fun DeleteButton(deleting: Boolean, onDelete: () -> Unit) {
    if (deleting) {
        val label = stringResource(Res.string.message_deleting)
        Box(Modifier.size(IconButtonSize.Default.size).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            Spinner()
        }
    } else {
        IconButton(Lucide.Trash2, label = stringResource(Res.string.message_delete), onClick = onDelete)
    }
}
