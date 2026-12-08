package dev.whsp.ui.components.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedTop
import dev.whsp.ui.theme.WhspTheme

private val Glyph = 14.dp

/**
 * The line that closes a page or a list (design/LANGUAGE.md, Quiet text): a 14 dp [icon] in the subtle ink and a note in the quiet
 * one, over a dashed rule. What stays sealed (a lock: a message's page, the topics list), the end of the inbox's history.
 */
@Composable
fun Footnote(text: String, icon: ImageVector, modifier: Modifier = Modifier) = Footnote(AnnotatedString(text), icon, modifier)

/** The same, with [text] styled in parts: a bold lead-in in the muted ink, as the devices' "Sealed:" and "The server sees:". */
@Composable
fun Footnote(text: AnnotatedString, icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    Row(
        modifier.fillMaxWidth().dashedTop(colors.border).padding(top = WhspTheme.spacing.four),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
    ) {
        Icon(icon, contentDescription = null, tint = colors.fgSubtle, modifier = Modifier.padding(top = 1.dp).size(Glyph))
        Text(text, style = WhspTheme.type.note, color = colors.fgQuiet)
    }
}
