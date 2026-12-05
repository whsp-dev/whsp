package dev.whsp.ui.components.brand

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.composeunstyled.LocalTextStyle
import dev.whsp.ui.components.platform.rememberReducedMotion
import dev.whsp.ui.theme.WhspTheme

// The cursor's block (`Cursor.svelte`), drawn by CursorText: half an em wide, 0.9em tall, 0.1em below the baseline; it blinks on a 1.1 s cycle, on for the first half.
internal const val WIDTH_EM = 0.5f
internal const val HEIGHT_EM = 0.9f
internal const val DROP_EM = 0.1f
private const val BLINK_MS = 1100
private const val ON = 0.5f

// The web's `ml-1` after a heading.
internal val Gap = 4.dp

/** Where the cursor is in its blink, 0 to 1: it shows for the first half. Always 0 (showing) where the reader asked for less motion. */
@Composable
internal fun rememberBlink(): State<Float> {
    if (rememberReducedMotion()) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "cursor").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(BLINK_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "blink",
    )
}

internal fun Modifier.cursorBlock(blink: State<Float>, gap: Float, drop: Float, color: Color): Modifier = drawBehind {
    if (blink.value < ON) {
        drawRect(color, Offset(gap, drop), Size(size.width - gap, size.height))
    }
}
