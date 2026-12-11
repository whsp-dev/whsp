package dev.whsp.ui.components.message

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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedTop
import dev.whsp.ui.components.text.Footnote
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.components.text.TagTone
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_label
import dev.whsp.ui.resources.message_opened_here
import dev.whsp.ui.resources.message_opened_webhook
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// The topic chip at most 14rem, as MessageCard.svelte's; the message components' icons are `size-3.5`.
private val TopicMaxWidth = 224.dp
internal val SmallIcon = 14.dp

// A body this short, on one line, stands as the heading of a message without a title.
private const val SHORT_BODY = 80

/**
 * One message as a page of its own, under the screen's back bar: a meta line (the topic, the priority unless it's the default, the
 * [time]), then the title as the page's heading, its cursor in the priority's colour. A message without a title is headed by its
 * body when that's short and on one line, otherwise by its topic. The heading and the body are prose the reader can select and
 * copy. Then the tags, the link and the actions ([MessageLinks]), when the relay removes it ([expires], a [MessageExpiry]), and,
 * behind a dashed divider, where it was opened, and for one that came [byWebhook], that the server sealed it as it arrived. The
 * web shows messages only in its list (`MessageCard.svelte`, whose footer has the same [MessageExpiry]); this is the app's page
 * for one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageDetail(
    topic: String,
    priority: Int,
    title: String?,
    body: String,
    time: String,
    modifier: Modifier = Modifier,
    tags: List<String> = emptyList(),
    clickUrl: String? = null,
    actions: List<MessageAction> = emptyList(),
    byWebhook: Boolean = false,
    expires: String? = null,
) {
    val colors = WhspTheme.colors
    val type = WhspTheme.type
    val spacing = WhspTheme.spacing
    val heading = title ?: body.takeIf { it.length <= SHORT_BODY && '\n' !in it } ?: topic.ifBlank { body }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.six)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.three)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.three)) {
                Tag(topic, tone = TagTone.Topic, modifier = Modifier.widthIn(max = TopicMaxWidth))
                PriorityLabel(priority)
                Spacer(Modifier.weight(1f))
                Text(time, style = type.caption, color = colors.fgMuted, singleLine = true)
            }
            // Selectable too: a short body stands as the heading, and a title is worth copying as well.
            SelectionContainer { PageHeading(heading, cursorColor = priorityColor(priority, colors)) }
        }

        // A webhook message may have a title and no body.
        if (heading != body && body.isNotBlank()) {
            SelectionContainer {
                Text(body, style = type.prose, color = colors.fgPrimary)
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

        if (expires != null) MessageExpiry(expires)

        Footnote(stringResource(if (byWebhook) Res.string.message_opened_webhook else Res.string.message_opened_here), Lucide.Lock)
    }
}
