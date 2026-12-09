package dev.whsp.ui.components.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.composeunstyled.Text
import dev.whsp.ui.theme.WhspTheme

/**
 * What the screen is doing while it waits (`Busy.svelte`): a spinner and [message], read out politely. With [message] null the
 * line keeps its height and shows nothing, so the layout doesn't jump. Beside a busy button, whose own spinner says it's working,
 * [spinner] is false and the line has the words alone (design/LANGUAGE.md, Busy: one spinner, not two).
 */
@Composable
fun Busy(message: String?, modifier: Modifier = Modifier, spinner: Boolean = true) {
    Row(
        modifier = modifier.heightIn(min = MinHeight).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (message != null) {
            if (spinner) Spinner(tint = WhspTheme.colors.fgMuted)
            Text(message, style = WhspTheme.type.caption, color = WhspTheme.colors.fgMuted)
        }
    }
}
