package dev.whsp.ui.components.field

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.composeunstyled.Text
import dev.whsp.ui.theme.WhspTheme

/**
 * The line under a field: what it takes, or, [error], why what's in it won't do, in danger and read out at once (the search
 * field's hint; a topic's name).
 */
@Composable
fun FieldHint(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    val colors = WhspTheme.colors
    Text(
        text,
        style = WhspTheme.type.caption.copy(fontFamily = WhspTheme.type.sentence.fontFamily),
        color = if (error) colors.danger else colors.fgMuted,
        modifier = if (error) modifier.semantics { liveRegion = LiveRegionMode.Assertive } else modifier,
    )
}
