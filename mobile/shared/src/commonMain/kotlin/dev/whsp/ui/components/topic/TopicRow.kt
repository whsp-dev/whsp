package dev.whsp.ui.components.topic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_added_sealed
import dev.whsp.ui.resources.topic_added_sealed_muted
import dev.whsp.ui.resources.topic_added_webhook
import dev.whsp.ui.resources.topic_added_webhook_muted
import dev.whsp.ui.resources.topic_not_carried_tag
import dev.whsp.ui.resources.topic_paused
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// TopicCard.svelte's header: a 36 px square holding a 16 px icon, `px-4 py-3`, `gap-3`; the square's border at 40 % phosphor.
private val Badge = 36.dp
private val BadgeIcon = 16.dp
private const val BADGE_BORDER = 0.4f

/**
 * A topic in a list (the header of the web's `TopicCard.svelte`): its badge (how it receives messages in phosphor, a lock, or
 * Lucide's webhook when [webhook]; a crossed-out bell when [muted]), its [name], then when it was [added] and that way's word
 * ("sealed" or "webhook"), the topic page's line, and [actions] at the end, such as mute, rename and delete as ghost icon buttons. A
 * muted topic's frame is dashed. The top rule turns phosphor while the row is pressed or focused, as the web's on hover.
 * [selected] marks the row whose topic is open beside the list: the elevated surface in a strong frame, as a message row's.
 * A [paused] topic (past the plan's topic cap, so it takes no messages) has the muted look in colours, as the web's card does
 * (a dashed frame, the badge in grey, the name in fg-muted), never faded, so it stays as readable as any row, and a "paused" tag
 * before the actions; it still opens, to be deleted or read. A [gone] topic (one the server no longer carries) looks the same with
 * a crossed-out cloud and a "not on the server" tag, and wins over paused, as on the web.
 */
@Composable
fun TopicRow(
    name: String,
    added: String,
    muted: Boolean,
    webhook: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    paused: Boolean = false,
    gone: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val lit = pressed || focused
    val edge = if (selected) colors.borderStrong else colors.border
    // Muted, paused and gone look alike, as on the web: none takes the phosphor that says a topic is live.
    val quiet = muted || paused || gone
    val frame =
        if (quiet) {
            Modifier.dashedFrame(edge)
        } else {
            Modifier.frame(edge, top = if (lit) colors.accent else colors.borderStrong, topWidth = WhspGeometry.accentWidth)
        }
    Row(
        modifier =
        modifier
            .fillMaxWidth()
            .then(frame)
            .background(if (selected) colors.bgElevated else colors.bgSurface)
            .semantics { this.selected = selected }
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            ).padding(horizontal = spacing.four, vertical = spacing.three),
        horizontalArrangement = Arrangement.spacedBy(spacing.three),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopicBadge(muted, webhook, paused, gone, quiet)
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = WhspTheme.type.title,
                color = if (quiet) colors.fgMuted else colors.fgPrimary,
                singleLine = true,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(
                    when {
                        webhook && muted -> Res.string.topic_added_webhook_muted
                        webhook -> Res.string.topic_added_webhook
                        muted -> Res.string.topic_added_sealed_muted
                        else -> Res.string.topic_added_sealed
                    },
                    added,
                ),
                style = WhspTheme.type.caption,
                color = colors.fgMuted,
            )
        }
        StatusTag(paused, gone)
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.one), content = actions)
    }
}

/** Why the topic takes no messages: not on the server, which wins, or paused; nothing while it takes them. */
@Composable
private fun StatusTag(paused: Boolean, gone: Boolean) {
    when {
        gone -> Tag(stringResource(Res.string.topic_not_carried_tag))
        paused -> Tag(stringResource(Res.string.topic_paused))
    }
}

/**
 * A lock, or the webhook for a [webhook] topic, in phosphor; a crossed-out bell in grey for a muted topic, and a paused circle for a
 * [paused] one and a crossed-out cloud for a [gone] one, as on the web. [quiet] (muted, paused or gone) puts it in grey.
 */
@Composable
private fun TopicBadge(muted: Boolean, webhook: Boolean, paused: Boolean, gone: Boolean, quiet: Boolean) {
    val colors = WhspTheme.colors
    Box(
        Modifier
            .size(Badge)
            .frame(if (quiet) colors.borderStrong else colors.accent.copy(alpha = BADGE_BORDER))
            .background(if (quiet) colors.bgElevated else colors.accentMuted),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            when {
                gone -> Lucide.CloudOff
                paused -> Lucide.CirclePause
                muted -> Lucide.BellOff
                webhook -> Lucide.Webhook
                else -> Lucide.Lock
            },
            contentDescription = null,
            tint = if (quiet) colors.fgMuted else colors.accent,
            modifier = Modifier.size(BadgeIcon),
        )
    }
}
