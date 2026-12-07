package dev.whsp.ui.components.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

private const val EDGE = 0.6f
private const val FILL = 0.1f
private val IconSize = 16.dp

// The icon's `mt-0.5`, which sets it on the first line of text.
private val IconNudge = 2.dp

/**
 * A refusal under a form, read out as soon as it appears (`FormAlert.svelte`): a circled `!` and the sentence, in Inter, on a
 * tint of danger behind a 60 % danger hairline. [tone] Success has a check in phosphor instead, read out politely. Nothing shows
 * while [message] is null.
 */
@Composable
fun FormAlert(message: String?, modifier: Modifier = Modifier, tone: AlertTone = AlertTone.Danger) {
    if (message == null) return
    val colors = WhspTheme.colors
    val accent =
        when (tone) {
            AlertTone.Danger -> colors.danger
            AlertTone.Warning -> colors.warning
            AlertTone.Success -> colors.accent
        }
    Row(
        modifier =
        modifier
            .fillMaxWidth()
            .semantics { liveRegion = if (tone == AlertTone.Success) LiveRegionMode.Polite else LiveRegionMode.Assertive }
            .frame(accent.copy(alpha = EDGE))
            .background(accent.copy(alpha = FILL))
            .padding(horizontal = WhspTheme.spacing.three, vertical = WhspTheme.spacing.two),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            if (tone ==
                AlertTone.Success
            ) {
                Lucide.Check
            } else {
                Lucide.CircleAlert
            },
            contentDescription = null,
            tint = accent,
            modifier = Modifier.padding(top = IconNudge).size(IconSize),
        )
        Text(message, style = WhspTheme.type.sentence, color = colors.fgPrimary)
    }
}
