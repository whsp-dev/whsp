package dev.whsp.ui.components.device

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.dashedTop
import dev.whsp.ui.theme.WhspTheme

// The same 36 px square as a device's glyph, empty and dashed.
private val Glyph = 36.dp

/** A place the account still has, under its devices (design/devices.html, `.slot-free`): an empty dashed square and [text]. */
@Composable
fun FreePlaceRow(text: String, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    Row(
        modifier.fillMaxWidth().dashedTop(colors.border).padding(horizontal = WhspTheme.spacing.four, vertical = WhspTheme.spacing.three),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(Glyph).dashedFrame(colors.borderStrong))
        Text(text, style = WhspTheme.type.note, color = colors.fgQuiet, modifier = Modifier.weight(1f))
    }
}
