package dev.whsp.ui.components.message

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * A message's priority, unless it's the default (3): one or two chevrons, down for low and up for high, and its name (the web's
 * `priorityLabel`). The high ones are in the most urgent colour.
 */
@Composable
internal fun PriorityLabel(priority: Int, modifier: Modifier = Modifier) {
    val name = priorityName(priority) ?: return
    val colors = WhspTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one)) {
        Icon(
            imageVector =
            when (priority) {
                1 -> Lucide.ChevronsDown
                2 -> Lucide.ChevronDown
                4 -> Lucide.ChevronUp
                else -> Lucide.ChevronsUp
            },
            contentDescription = null,
            tint = if (priority >= HIGH) colors.prio5 else colors.fgSubtle,
            modifier = Modifier.size(SmallIcon),
        )
        Text(stringResource(name), style = WhspTheme.type.caption, color = colors.fgMuted)
    }
}

private const val HIGH = 4
