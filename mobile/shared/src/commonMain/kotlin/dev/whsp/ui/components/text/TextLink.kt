package dev.whsp.ui.components.text

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme

// The web's `link-quiet`: the text in the primary colour, underlined 4 px below the baseline in phosphor at 60 %.
private val UnderlineOffset = 4.dp
private const val UNDERLINE = 0.6f

/**
 * A quiet text link (the web's `link-quiet`): [text] in the primary colour over a phosphor underline. With [onClick] it's a link of
 * its own ("Create one", "Forgot password?"); without, it's the look of a link inside something clickable (a message's link).
 */
@Composable
fun TextLink(text: String, modifier: Modifier = Modifier, style: TextStyle = WhspTheme.type.caption, onClick: (() -> Unit)? = null) {
    val colors = WhspTheme.colors
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text = text,
        style = style.copy(color = colors.fgPrimary),
        onTextLayout = { layout = it },
        modifier =
        modifier
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .drawBehind {
                val result = layout ?: return@drawBehind
                val y = UnderlineOffset.toPx()
                val thickness = WhspGeometry.borderWidth.toPx()
                for (line in 0 until result.lineCount) {
                    val baseline = result.getLineBaseline(line) + y
                    drawLine(
                        color = colors.accent.copy(alpha = UNDERLINE),
                        start = Offset(result.getLineLeft(line), baseline),
                        end = Offset(result.getLineRight(line), baseline),
                        strokeWidth = thickness,
                    )
                }
            },
    )
}
