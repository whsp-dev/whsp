package dev.whsp.ui.components.brand

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import dev.whsp.ui.theme.WhspTheme

/** The id that [cursorInlineContent] answers to, for `appendInlineContent(CURSOR_ID)`. */
internal const val CURSOR_ID = "whsp.cursor"

/**
 * The cursor as inline text content, so it sits on the text's baseline and wraps with the last word, as on the web. [gap] puts it
 * a little after the text, as after a heading. [CursorText] is the component; this is its part.
 */
@Composable
internal fun cursorInlineContent(style: TextStyle, gap: Boolean = true): Map<String, InlineTextContent> {
    val density = LocalDensity.current
    val fontPx = with(density) { style.fontSize.toPx() }
    val gapPx = if (gap) with(density) { Gap.toPx() } else 0f
    val gapEm = gapPx / fontPx
    val blink = rememberBlink()
    val color = WhspTheme.colors.accent
    return mapOf(
        CURSOR_ID to
            InlineTextContent(Placeholder((WIDTH_EM + gapEm).em, HEIGHT_EM.em, PlaceholderVerticalAlign.AboveBaseline)) {
                Box(Modifier.fillMaxSize().cursorBlock(blink, gapPx, DROP_EM * fontPx, color))
            },
    )
}
