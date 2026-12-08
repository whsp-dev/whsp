package dev.whsp.ui.components.field

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.modifier.keepsKeyboard
import dev.whsp.ui.components.modifier.ring
import dev.whsp.ui.theme.WhspTheme

// ui/input: 36 px tall (h-9), 12 px either side (px-3); the placeholder at 70 % of the muted colour.
internal val FieldHeight = 36.dp
internal val ShowIcon = 14.dp
internal const val PLACEHOLDER = 0.7f
internal const val DISABLED = 0.5f

/**
 * The well's border: danger when refused, phosphor with a 1 px ring while focused (2 px in all), else the strong hairline. A line
 * tall, or at least [minHeight] and growing with what it holds.
 */
@Composable
internal fun Modifier.well(focused: Boolean, isError: Boolean, minHeight: Dp? = null): Modifier {
    val colors = WhspTheme.colors
    val border =
        when {
            isError -> colors.danger
            focused -> colors.accent
            else -> colors.borderStrong
        }
    return keepsKeyboard()
        .fillMaxWidth()
        .then(if (minHeight == null) Modifier.height(FieldHeight) else Modifier.heightIn(min = minHeight))
        .then(if (focused && !isError) Modifier.ring(colors.accent) else Modifier)
        .frame(border)
        .background(colors.bgSubtle)
}

/**
 * What a well holds: the [inner] text field, a line tall, centred top to bottom with the web's `px-3`, and the [placeholder] behind
 * it while [empty] (`placeholder:text-muted-foreground`). The text and password fields share it, so their text sits alike.
 */
@Composable
internal fun FieldBox(placeholder: String?, empty: Boolean, inner: @Composable () -> Unit) {
    val colors = WhspTheme.colors
    Box(Modifier.fillMaxSize().padding(horizontal = WhspTheme.spacing.three), contentAlignment = Alignment.CenterStart) {
        if (empty && placeholder != null) {
            Text(placeholder, style = WhspTheme.type.small, color = colors.fgMuted.copy(alpha = PLACEHOLDER), singleLine = true)
        }
        inner()
    }
}
