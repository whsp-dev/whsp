package dev.whsp.ui.components.selection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.modifier.touchTarget
import dev.whsp.ui.theme.WhspTheme

// As tall as a small button (`h-8`), its name at most 14rem, as a message's topic chip is.
private val ChipHeight = 32.dp
private val ChipMaxWidth = 224.dp

/**
 * One filter of a list that's on or off, in a row of them: a hairline box with its [label] in muted mono; picked, it takes the
 * picked toggle's look (`ThemeToggle`): the elevated background, a strong hairline and the text in full.
 */
@Composable
fun FilterChip(label: String, selected: Boolean, onSelectedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    Box(
        modifier
            .touchTarget()
            .height(ChipHeight)
            .widthIn(max = ChipMaxWidth)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = onSelectedChange)
            .frame(if (selected) colors.borderStrong else colors.border)
            .background(if (selected) colors.bgElevated else colors.bgSurface)
            .padding(horizontal = WhspTheme.spacing.three),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = WhspTheme.type.caption, color = if (selected) colors.fgPrimary else colors.fgMuted, singleLine = true)
    }
}
