package dev.whsp.ui.components.message

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.components.text.TagTone
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_delete
import dev.whsp.ui.resources.message_label
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// MessageCard.svelte: `px-4 py-3 gap-3`, the topic chip at most 14rem, icons `size-3.5`; links underlined at 60 % phosphor.
private val TopicMaxWidth = 224.dp
internal val SmallIcon = 14.dp
internal const val UNDERLINE = 0.6f

/**
 * One message, as its sender wrote it (`MessageCard.svelte`): a hairline card with a 2 px rule down its start edge in the
 * priority's colour; the topic, the priority (unless it's the default) and the [time]; the title and body in Inter; the tags; a
 * link and action buttons, opened only for http and https; then Delete. [error] shows under it when a delete was refused.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageCard(
    topic: String,
    priority: Int,
    title: String?,
    body: String,
    time: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    tags: List<String> = emptyList(),
    clickUrl: String? = null,
    actions: List<MessageAction> = emptyList(),
    deleting: Boolean = false,
    error: String? = null,
) {
    val colors = WhspTheme.colors
    val type = WhspTheme.type
    val spacing = WhspTheme.spacing
    Column(
        modifier
            .fillMaxWidth()
            .frame(colors.border, left = priorityRule(priority, colors), leftWidth = WhspGeometry.accentWidth)
            .background(colors.bgSurface)
            .padding(horizontal = spacing.four, vertical = spacing.three),
        verticalArrangement = Arrangement.spacedBy(spacing.three),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.three)) {
            Tag(topic, tone = TagTone.Topic, modifier = Modifier.widthIn(max = TopicMaxWidth))
            PriorityLabel(priority)
            Spacer(Modifier.weight(1f))
            Text(time, style = type.caption, color = colors.fgMuted, singleLine = true)
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.one)) {
            if (title != null) {
                Text(title, style = type.messageTitle, color = colors.fgPrimary)
                Text(body, style = type.messageBody, color = colors.fgMuted)
            } else {
                Text(body, style = type.messageBody, color = colors.fgPrimary)
            }
        }

        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.oneHalf), verticalArrangement = Arrangement.spacedBy(spacing.oneHalf)) {
                tags.forEach { Tag(stringResource(Res.string.message_label, it), tone = TagTone.Label) }
            }
        }

        if (clickUrl != null || actions.isNotEmpty()) {
            MessageLinks(clickUrl, actions)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(
                text = stringResource(Res.string.message_delete),
                onClick = { if (!deleting) onDelete() },
                variant = ButtonVariant.Ghost,
                size = ButtonSize.Xs,
                icon = Lucide.Trash2,
                busy = deleting,
            )
        }
        FormAlert(error)
    }
}
