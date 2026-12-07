package dev.whsp.ui.components.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.brand.CursorText
import dev.whsp.ui.theme.WhspTheme

// `max-w-prose`: 65ch of Inter at 14 px, about 600 px.
private val Prose = 600.dp

/**
 * A screen's heading with a blinking block cursor after it (`PageHeading.svelte`), [step] above it for a screen in parts, and
 * [meta] under it (the page's facts, a status in mono, as "added 7 Dec 2026") and [description], its lead, in Inter. The cursor stays with the last word, so it never wraps onto a line of its own; it's phosphor
 * unless [cursorColor] says otherwise. There's one cursor on screen: a heading beside the one that has it leaves it out ([cursor]).
 */
@Composable
fun PageHeading(
    title: String,
    modifier: Modifier = Modifier,
    step: String? = null,
    meta: String? = null,
    description: String? = null,
    cursorColor: Color = WhspTheme.colors.accent,
    cursor: Boolean = true,
) {
    val colors = WhspTheme.colors
    val type = WhspTheme.type
    Column(modifier, verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        if (step != null) Text(step, style = type.caption, color = colors.fgMuted)
        CursorText(
            text = title,
            style = type.heading,
            color = colors.fgPrimary,
            cursorColor = cursorColor,
            cursor = cursor,
            modifier =
            Modifier.clearAndSetSemantics {
                heading()
                this.text = AnnotatedString(title)
            },
        )
        if (meta != null) Text(meta, style = type.caption, color = colors.fgMuted)
        if (description != null) {
            Text(description, style = type.prose, color = colors.fgMuted, modifier = Modifier.widthIn(max = Prose))
        }
    }
}
