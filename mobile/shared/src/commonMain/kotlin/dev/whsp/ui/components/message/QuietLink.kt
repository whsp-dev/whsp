package dev.whsp.ui.components.message

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme

// The web's `link-quiet`: the text in the primary colour, underlined 4 px below the baseline in phosphor at 60 %.
private val UnderlineOffset = 4.dp

@Composable
internal fun QuietLink(text: String) {
    val colors = WhspTheme.colors
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text = text,
        style = WhspTheme.type.caption.copy(color = colors.fgPrimary),
        onTextLayout = { layout = it },
        modifier =
        Modifier.drawBehind {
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
