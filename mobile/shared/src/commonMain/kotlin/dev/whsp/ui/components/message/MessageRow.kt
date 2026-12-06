package dev.whsp.ui.components.message

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.components.text.TagTone
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_unread
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// The live dot's square, smaller: 6 px.
private val UnreadDot = 6.dp
private val RowTopicMaxWidth = 160.dp
private const val BODY_LINES = 2

/**
 * One message in a list, to open on its own ([MessageDetail]): `MessageCard.svelte`'s hairline card and priority rule, the topic,
 * priority and [time] on one line, then the title on one line and the body on two. [unread] puts a phosphor square before the
 * topic and the title in full colour. [selected] marks the row whose message is open beside the list: the elevated surface in a
 * strong frame, the title in full colour, the priority rule kept.
 */
@Composable
fun MessageRow(
    topic: String,
    priority: Int,
    title: String?,
    body: String,
    time: String,
    unread: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val colors = WhspTheme.colors
    val type = WhspTheme.type
    val spacing = WhspTheme.spacing
    val unreadText = stringResource(Res.string.message_unread)
    Column(
        modifier
            .fillMaxWidth()
            .frame(if (selected) colors.borderStrong else colors.border, left = priorityRule(priority, colors), leftWidth = WhspGeometry.accentWidth)
            .background(if (selected) colors.bgElevated else colors.bgSurface)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                if (unread) stateDescription = unreadText
                this.selected = selected
            }
            .padding(horizontal = spacing.four, vertical = spacing.three),
        verticalArrangement = Arrangement.spacedBy(spacing.two),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.two)) {
            if (unread) Box(Modifier.size(UnreadDot).background(colors.accent))
            Tag(topic, tone = TagTone.Topic, modifier = Modifier.widthIn(max = RowTopicMaxWidth))
            PriorityLabel(priority)
            Spacer(Modifier.weight(1f))
            Text(time, style = type.caption, color = colors.fgMuted, singleLine = true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.one)) {
            val lead = if (unread || selected) colors.fgPrimary else colors.fgMuted
            if (title != null) {
                Text(title, style = type.messageTitle, color = lead, singleLine = true, overflow = TextOverflow.Ellipsis)
                Text(body, style = type.messageBody, color = colors.fgMuted, maxLines = BODY_LINES, overflow = TextOverflow.Ellipsis)
            } else {
                Text(body, style = type.messageBody, color = lead, maxLines = BODY_LINES, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
