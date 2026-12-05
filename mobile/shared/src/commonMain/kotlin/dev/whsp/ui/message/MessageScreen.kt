package dev.whsp.ui.message

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.formatDateTime
import dev.whsp.ui.common.text
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.message.MessageAction
import dev.whsp.ui.components.message.MessageCard
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_gone_body
import dev.whsp.ui.resources.message_gone_title
import org.jetbrains.compose.resources.stringResource

/**
 * One message on its own, whole, as its sender wrote it ([MessageCard]): the full date, every tag, the link and the actions (opened
 * only for http and https) and Delete. A message that's gone says so.
 */
@Composable
fun MessageScreen(uiState: MessageUiState, onBack: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    ScreenColumn(modifier) {
        BackBar(onBack = onBack)
        val message = uiState.message
        when {
            uiState.gone -> EmptyState(stringResource(Res.string.message_gone_title), text = stringResource(Res.string.message_gone_body))
            message != null -> {
                val payload = message.payload
                MessageCard(
                    topic = uiState.topicName,
                    priority = payload.priority,
                    title = payload.title,
                    body = payload.body,
                    time = formatDateTime(message.relay.createdAtMs),
                    onDelete = onDelete,
                    tags = payload.tags,
                    clickUrl = payload.clickUrl,
                    actions = payload.actions.map { MessageAction(it.label, it.url) },
                    deleting = uiState.deleting,
                    error = uiState.error?.text(),
                )
            }
        }
    }
}
