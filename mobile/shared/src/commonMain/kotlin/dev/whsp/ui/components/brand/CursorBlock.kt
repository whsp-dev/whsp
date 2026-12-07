package dev.whsp.ui.components.brand

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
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
import kotlinx.coroutines.delay

// The cursor's block (`Cursor.svelte`), drawn by CursorText: half an em wide, 0.9em tall, 0.1em below the baseline; it blinks on a 1.1 s cycle, on for the first half.
internal const val WIDTH_EM = 0.5f
internal const val HEIGHT_EM = 0.9f
internal const val DROP_EM = 0.1f
private const val BLINK_MS = 1100
private const val HALF_MS = BLINK_MS / 2L

// The web's `ml-1` after a heading.
internal val Gap = 4.dp

/**
 * Whether the cursor shows: on for half the cycle, off for the other half. Always on where the reader asked for less motion.
 * It flips on a timer rather than animating, so the window redraws twice a cycle instead of every frame (the web's `steps(1)`).
 */
@Composable
internal fun rememberBlink(): State<Boolean> {
    val reduced = rememberReducedMotion()
    return produceState(initialValue = true, reduced) {
        value = true
        if (reduced) return@produceState
        while (true) {
            delay(HALF_MS)
            value = !value
        }
    }
}

internal fun Modifier.cursorBlock(shown: State<Boolean>, gap: Float, drop: Float, color: Color): Modifier = drawBehind {
    if (shown.value) {
        drawRect(color, Offset(gap, drop), Size(size.width - gap, size.height))
    }
}
