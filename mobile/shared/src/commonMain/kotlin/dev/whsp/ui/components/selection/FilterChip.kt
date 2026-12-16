package dev.whsp.ui.components.selection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.modifier.touchTarget
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

// As tall as a small button (`h-8`), its name at most 14rem, as a message's topic chip is.
private val ChipHeight = 32.dp
private val ChipMaxWidth = 224.dp

// A muted chip's bell-off: the caption's size (`1.1em` of 12 px), 6 dp before the name.
private val MutedIconSize = 13.dp
private val MutedIconGap = 6.dp

/**
 * One filter of a list that's on or off, in a row of them: a hairline box with its [label] in muted mono; picked, it takes the
 * picked toggle's look (`ThemeToggle`): the elevated background, a strong hairline and the text in full. A [muted] one (a topic
 * that sends no notifications) has the muted look, a dashed strong hairline and a bell-off before its name, and says so with
 * [description] (`"backups, muted"`), which a screen reader reads in place of the label.
 */
@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    description: String? = null,
) {
    val colors = WhspTheme.colors
    val content = if (selected) colors.fgPrimary else colors.fgMuted
    Row(
        modifier
            .touchTarget()
            .height(ChipHeight)
            .widthIn(max = ChipMaxWidth)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = onSelectedChange)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .then(
                when {
                    muted -> Modifier.dashedFrame(colors.borderStrong)
                    selected -> Modifier.frame(colors.borderStrong)
                    else -> Modifier.frame(colors.border)
                },
            )
            .background(if (selected) colors.bgElevated else colors.bgSurface)
            .padding(horizontal = WhspTheme.spacing.three),
        horizontalArrangement = Arrangement.spacedBy(MutedIconGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (muted) Icon(Lucide.BellOff, contentDescription = null, tint = content, modifier = Modifier.size(MutedIconSize))
        Text(
            label,
            modifier = if (description != null) Modifier.clearAndSetSemantics {} else Modifier,
            style = WhspTheme.type.caption,
            color = content,
            singleLine = true,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
