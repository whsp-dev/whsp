package dev.whsp.ui.components.code

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.button.IconButtonFrame
import dev.whsp.ui.components.platform.rememberShareText
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

/**
 * Hands [value] to the system's share sheet; [label] names what for screen readers ("Share publish key of alerts"). It sits flush
 * at the end of a well beside [CopyButton], behind a hairline, in the same look, so a key or a command can go straight into a
 * message to whoever runs the machine that sends.
 */
@Composable
internal fun ShareButton(value: String, label: String, modifier: Modifier = Modifier) {
    val share = rememberShareText()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    IconButtonFrame(
        icon = Lucide.Share2,
        label = label,
        onClick = { share(value, bounds) },
        modifier = modifier.onGloballyPositioned { bounds = it.boundsInWindow() },
        variant = ButtonVariant.Ghost,
        iconSize = CopyIcon,
        enabled = true,
        tint = WhspTheme.colors.fgPrimary,
        boxModifier = Modifier.attachedButton(WhspTheme.colors.border),
    )
}
