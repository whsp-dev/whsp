package dev.whsp.ui.components.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

private const val EDGE = 0.6f
private const val FILL = 0.1f
private val IconSize = 16.dp

// The icon's `mt-0.5`, which sets it on the first line of text.
private val IconNudge = 2.dp

// The sentence's `basis-60`: narrower than this beside the action, the action goes to the next line.
private val SentenceBasis = 240.dp

/**
 * An alert (`Notice.svelte`, and `FormAlert.svelte` under a form; design/LANGUAGE.md, Alerts): the sentence in Inter beside its
 * icon, on a 10 % tint of the [tone] inside a 60 % hairline of it. The icon is a circled `!`, a check for [AlertTone.Accent],
 * unless [icon] names what it's about. [AlertTone.Muted] has the muted look instead: a dashed strong hairline, no fill, a bell-off
 * and the sentence in fg-muted. Danger and warning are read out at once, accent politely, muted not at all (it follows the
 * reader's own pick). An [action], if any, sits at the end of the line, or under the sentence when they don't fit side by side.
 * Nothing shows while [message] is null.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormAlert(
    message: String?,
    modifier: Modifier = Modifier,
    tone: AlertTone = AlertTone.Danger,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    if (message == null) return
    val colors = WhspTheme.colors
    val accent =
        when (tone) {
            AlertTone.Danger -> colors.danger
            AlertTone.Warning -> colors.warning
            AlertTone.Accent -> colors.accent
            AlertTone.Muted -> colors.fgMuted
        }
    val frame =
        if (tone == AlertTone.Muted) {
            Modifier.dashedFrame(colors.borderStrong)
        } else {
            Modifier.frame(accent.copy(alpha = EDGE)).background(accent.copy(alpha = FILL))
        }
    val live =
        when (tone) {
            AlertTone.Danger, AlertTone.Warning -> Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
            AlertTone.Accent -> Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            AlertTone.Muted -> Modifier
        }
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .then(live)
            .then(frame)
            .padding(horizontal = WhspTheme.spacing.three, vertical = WhspTheme.spacing.two),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three),
        verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).widthIn(min = SentenceBasis),
            horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                icon ?: when (tone) {
                    AlertTone.Accent -> Lucide.Check
                    AlertTone.Muted -> Lucide.BellOff
                    else -> Lucide.CircleAlert
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.padding(top = IconNudge).size(IconSize),
            )
            Text(message, style = WhspTheme.type.sentence, color = if (tone == AlertTone.Muted) colors.fgMuted else colors.fgPrimary)
        }
        action?.invoke()
    }
}
