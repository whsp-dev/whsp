package dev.whsp.ui.components.feedback

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.LocalContentColor
import dev.whsp.ui.components.platform.rememberReducedMotion
import dev.whsp.ui.icons.Lucide

// Tailwind's animate-spin: a turn a second, at a steady speed.
private const val TURN_MS = 1000
private const val TURN = 360f
private val SpinnerSize = 16.dp
internal val MinHeight = 20.dp

/** A spinner that turns once a second, or holds still where the reader asked for less motion. */
@Composable
fun Spinner(modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val still = rememberReducedMotion()
    val turn =
        if (still) {
            null
        } else {
            rememberInfiniteTransition(label = "spinner").animateFloat(0f, TURN, infiniteRepeatable(tween(TURN_MS, easing = LinearEasing)), label = "turn")
        }
    Icon(
        Lucide.LoaderCircle,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(SpinnerSize).graphicsLayer { rotationZ = turn?.value ?: 0f },
    )
}
