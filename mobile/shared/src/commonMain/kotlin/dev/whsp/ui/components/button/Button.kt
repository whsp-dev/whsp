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

/**
 * A button with [text] and, before it, an optional Lucide [icon] (`ui/button`). While [busy] a spinner takes the icon's place and
 * a press does nothing, but the button keeps its focus, as the web's `aria-disabled` does.
 */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    size: ButtonSize = ButtonSize.Default,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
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
