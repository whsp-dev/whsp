package dev.whsp.ui.components.brand

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * [text] with the block cursor where it ends, like a terminal's (`Cursor.svelte` after a heading or a command): the cursor sits on
 * the text's baseline, sized for [style] (half an em by 0.9em), wraps with the last word and blinks only where motion is welcome.
 * [gap] leaves the web's `ml-1` before it, as after a heading; without it the cursor follows the text's own last space. Screen
 * readers read the text alone.
 */
@Composable
fun CursorText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, gap: Boolean = true) {
    BasicText(
        text =
        buildAnnotatedString {
            append(text)
            // The cursor stands in for a word joiner, so no line breaks between the last word and it.
            appendInlineContent(CURSOR_ID, WORD_JOINER)
        },
        style = style.copy(color = color),
        inlineContent = cursorInlineContent(style, gap),
        modifier = modifier,
    )
}

private const val WORD_JOINER = "\u2060"
