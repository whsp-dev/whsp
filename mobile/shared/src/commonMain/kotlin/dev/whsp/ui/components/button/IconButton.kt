package dev.whsp.ui.components.button

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon

/** A square button showing only [icon]; [label] names it for screen readers, as the web's `aria-label`. */
@Composable
fun IconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Ghost,
    size: IconButtonSize = IconButtonSize.Default,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
) {
    IconButtonFrame(
        icon = icon,
        label = label,
        onClick = onClick,
        variant = variant,
        iconSize = size.icon,
        enabled = enabled,
        tint = tint,
        modifier = modifier,
        boxModifier = Modifier.size(size.size),
    )
}

/** An icon button shaped by [boxModifier] rather than a size, as the copy button flush at the end of a well. */
@Composable
internal fun IconButtonFrame(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    variant: ButtonVariant,
    iconSize: Dp,
    enabled: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    boxModifier: Modifier = Modifier,
) {
    ButtonFrame(
        onClick = onClick,
        variant = variant,
        enabled = enabled,
        padding = PaddingValues(0.dp),
        gap = 0.dp,
        boxModifier = boxModifier.semantics { contentDescription = label },
        modifier = modifier,
    ) {
        if (tint == Color.Unspecified) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = tint)
        }
    }
}
