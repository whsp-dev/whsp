package dev.whsp.ui.components.text

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspTheme

// The chip's box: `px-1.5 py-0.5`; `border-phosphor/60` for Now.
private val PaddingX = 6.dp
private val PaddingY = 2.dp
private const val NOW_BORDER = 0.6f

/** A small label in a hairline box (`site/Tag.svelte` and the chips in `MessageCard.svelte`), never a date. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, tone: TagTone = TagTone.Plain) {
    val colors = WhspTheme.colors
    val box =
        when (tone) {
            TagTone.Planned -> modifier.dashedFrame(colors.border)
            TagTone.Now -> modifier.frame(colors.accent.copy(alpha = NOW_BORDER))
            TagTone.Label -> modifier.frame(colors.border).background(colors.bgElevated)
            TagTone.Plain, TagTone.Topic -> modifier.frame(colors.border)
        }
    val color =
        when (tone) {
            TagTone.Now -> colors.accent
            TagTone.Topic -> colors.fgPrimary
            TagTone.Plain, TagTone.Planned, TagTone.Label -> colors.fgMuted
        }
    Text(
        text = text,
        modifier = box.padding(horizontal = PaddingX, vertical = PaddingY),
        style = WhspTheme.type.caption,
        color = color,
        singleLine = true,
        overflow = TextOverflow.Ellipsis,
    )
}
