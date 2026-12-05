package dev.whsp.ui.components.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.composeunstyled.Text
import dev.whsp.ui.theme.WhspTheme

/**
 * The label over a list or a part of one (the inbox's `messages-heading`, a day in the list): muted capitals spaced wide, and
 * [count] after it in phosphor.
 */
@Composable
fun ListHeading(text: String, modifier: Modifier = Modifier, count: String? = null) {
    Row(modifier.semantics(mergeDescendants = true) { heading() }, horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
        Text(text.uppercase(), style = WhspTheme.type.overline, color = WhspTheme.colors.fgMuted, singleLine = true)
        if (count != null) Text(count, style = WhspTheme.type.overline, color = WhspTheme.colors.accent, singleLine = true)
    }
}
