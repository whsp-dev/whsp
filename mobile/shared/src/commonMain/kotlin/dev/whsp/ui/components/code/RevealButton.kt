package dev.whsp.ui.components.code

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.button.IconButtonFrame
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

/**
 * Shows or hides a concealed value, flush in its well beside the copy button (the eye of the web's `KeyField.svelte`): an eye
 * while it's [revealed] false, a crossed-out eye while it's shown. [label] names what it does now ("Reveal webhook URL of alerts").
 */
@Composable
fun RevealButton(revealed: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    IconButtonFrame(
        icon = if (revealed) Lucide.EyeOff else Lucide.Eye,
        label = label,
        onClick = onClick,
        modifier = modifier,
        variant = ButtonVariant.Ghost,
        iconSize = CopyIcon,
        enabled = true,
        tint = colors.fgPrimary,
        boxModifier = Modifier.attachedButton(colors.border),
    )
}
