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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.field.DISABLED
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_added_sealed
import dev.whsp.ui.resources.topic_added_sealed_muted
import dev.whsp.ui.resources.topic_added_webhook
import dev.whsp.ui.resources.topic_added_webhook_muted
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
 * A [paused] topic (past the plan's topic cap, so it takes no messages) has its badge and lines in the disabled look, and a
 * "paused" tag before the actions; it still opens, to be deleted or read.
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
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val lit = pressed || focused
    val edge = if (selected) colors.borderStrong else colors.border
    val frame =
        if (muted) {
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
        val dim = Modifier.alpha(if (paused) DISABLED else 1f)
        Box(dim) { TopicBadge(muted, webhook) }
        Column(Modifier.weight(1f).then(dim)) {
            Text(
                name,
                style = WhspTheme.type.title,
                color = if (muted) colors.fgMuted else colors.fgPrimary,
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
        if (paused) Tag(stringResource(Res.string.topic_paused))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.one), content = actions)
    }
}

/** A lock, or the webhook for a [webhook] topic, in phosphor; a crossed-out bell in grey for a muted topic. */
@Composable
private fun TopicBadge(muted: Boolean, webhook: Boolean) {
    val colors = WhspTheme.colors
    Box(
        Modifier
            .size(Badge)
            .frame(if (muted) colors.borderStrong else colors.accent.copy(alpha = BADGE_BORDER))
            .background(if (muted) colors.bgElevated else colors.accentMuted),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            when {
                muted -> Lucide.BellOff
                webhook -> Lucide.Webhook
                else -> Lucide.Lock
            },
            contentDescription = null,
            tint = if (muted) colors.fgMuted else colors.accent,
            modifier = Modifier.size(BadgeIcon),
        )
    }
}
