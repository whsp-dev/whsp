package dev.whsp.ui.components.field

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.composeunstyled.Text
import dev.whsp.ui.theme.WhspTheme

/** A label over a field, with an optional [action] at the end of its line (`ui/label`, `gap-2`). */
@Composable
internal fun Labelled(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    field: @Composable () -> Unit,
) {
    Column(modifier.alpha(if (enabled) 1f else DISABLED), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = WhspTheme.type.label, color = WhspTheme.colors.fgMuted, modifier = Modifier.weight(1f))
            if (action != null) action()
        }
        field()
    }
}
