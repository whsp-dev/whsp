package dev.whsp.ui.components.button

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.feedback.Spinner
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.theme.WhspType

private fun textFor(size: ButtonSize, type: WhspType): TextStyle = when (size) {
    ButtonSize.Xs -> type.buttonXs
    ButtonSize.Sm -> type.buttonSmall
    ButtonSize.Default, ButtonSize.Lg -> type.button
}

/** A button with [text] and, before it, an optional Lucide [icon] (`ui/button`). One that can be busy is the other [Button]. */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    size: ButtonSize = ButtonSize.Default,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) = ButtonContent(text, onClick, variant, size, icon, enabled, busy = false, modifier = modifier)

/**
 * A button that can be [busy]: while it is, a spinner takes its [icon]'s place, so it never changes size (design/LANGUAGE.md,
 * Busy), and a press does nothing, but the button keeps its focus, as the web's `aria-disabled` does. The icon is required: a
 * spinner added before a word would widen it.
 */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector,
    busy: Boolean,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    size: ButtonSize = ButtonSize.Default,
    enabled: Boolean = true,
) = ButtonContent(text, onClick, variant, size, icon, enabled, busy, modifier = modifier)

@Composable
private fun ButtonContent(
    text: String,
    onClick: () -> Unit,
    variant: ButtonVariant,
    size: ButtonSize,
    icon: ImageVector?,
    enabled: Boolean,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    ButtonFrame(
        onClick = { if (!busy) onClick() },
        variant = variant,
        enabled = enabled,
        padding = PaddingValues(horizontal = size.padding),
        gap = size.gap,
        boxModifier = Modifier.height(size.height),
        modifier = modifier,
    ) {
        when {
            busy -> Spinner(Modifier.size(size.icon))
            icon != null -> Icon(icon, contentDescription = null, modifier = Modifier.size(size.icon))
        }
        Text(text, style = textFor(size, WhspTheme.type), singleLine = true)
    }
}
