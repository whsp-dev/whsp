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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_added
import dev.whsp.ui.resources.topic_added_muted
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// TopicCard.svelte's header: a 36 px square holding a 16 px icon, `px-4 py-3`, `gap-3`; the square's border at 40 % phosphor.
private val Badge = 36.dp
private val BadgeIcon = 16.dp
private const val BADGE_BORDER = 0.4f

/**
 * A topic in a list (the header of the web's `TopicCard.svelte`): its badge (a terminal in phosphor, or a crossed-out bell when
 * [muted]), its [name] and when it was [added], and [actions] at the end, such as mute, rename and delete as ghost icon buttons. A
 * muted topic's frame is dashed. The top rule turns phosphor while the row is pressed or focused, as the web's on hover.
 */
@Composable
fun TopicRow(
    name: String,
    added: String,
    muted: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val lit = pressed || focused
    val frame =
        if (muted) {
            Modifier.dashedFrame(colors.border)
        } else {
            Modifier.frame(colors.border, top = if (lit) colors.accent else colors.borderStrong, topWidth = WhspGeometry.accentWidth)
        }
    Row(
        modifier =
        modifier
            .fillMaxWidth()
            .then(frame)
            .background(colors.bgSurface)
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
        Box(
            Modifier
                .size(Badge)
                .frame(if (muted) colors.borderStrong else colors.accent.copy(alpha = BADGE_BORDER))
                .background(if (muted) colors.bgElevated else colors.accentMuted),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (muted) Lucide.BellOff else Lucide.Terminal,
                contentDescription = null,
                tint = if (muted) colors.fgMuted else colors.accent,
                modifier = Modifier.size(BadgeIcon),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = WhspTheme.type.title,
                color = if (muted) colors.fgMuted else colors.fgPrimary,
                singleLine = true,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(if (muted) Res.string.topic_added_muted else Res.string.topic_added, added),
                style = WhspTheme.type.caption,
                color = colors.fgMuted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.one), content = actions)
    }
}
