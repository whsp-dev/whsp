package dev.whsp.ui.components.selection

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.modifier.touchTarget
import dev.whsp.ui.components.platform.rememberReducedMotion
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme

// The switch: a 36 by 20 hairline track with a 12 px square thumb 3 px in from its end. The web has no switch yet
// (design/LANGUAGE.md, findings): this is drawn from the tokens, the way the web's controls are.
private val TrackWidth = 36.dp
private val TrackHeight = 20.dp
private val Thumb = 12.dp
private val ThumbInset = 3.dp
private const val DISABLED = 0.5f
private const val SLIDE_MS = 150

/**
 * An on/off switch with its [label] before it, the whole row one control: muted on the subtle well when off, phosphor on the
 * muted phosphor when on. For settings that take effect at once, such as a notification channel.
 */
@Composable
fun Toggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = WhspTheme.colors
    Row(
        modifier =
        modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else DISABLED)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .touchTarget(),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = WhspTheme.type.small, color = colors.fgPrimary, modifier = Modifier.weight(1f))
        // The whole row is the switch (toggleable above), so the track only draws: the thumb centred top to bottom, at the start
        // when off and the end when on.
        val side by animateFloatAsState(if (checked) 1f else -1f, animationSpec = if (rememberReducedMotion()) snap() else tween(SLIDE_MS))
        Box(
            Modifier
                .size(TrackWidth, TrackHeight)
                .frame(if (checked) colors.accent else colors.borderStrong)
                .background(if (checked) colors.accentMuted else colors.bgSubtle)
                .padding(horizontal = ThumbInset - WhspGeometry.borderWidth),
            contentAlignment = BiasAlignment(side, 0f),
        ) {
            Box(Modifier.size(Thumb).background(if (checked) colors.accent else colors.fgMuted))
        }
    }
}
