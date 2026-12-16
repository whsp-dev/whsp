package dev.whsp.ui.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import dev.whsp.ui.theme.WhspTheme

/**
 * Draws a [bgCanvas] scrim over the top system inset, fading to transparent over [fade] below it, so scrolling content passes
 * behind the status bar cleanly without colliding with its icons.
 */
@Composable
internal fun Modifier.statusBarScrim(): Modifier = statusBarScrim(
    insets = WindowInsets.safeDrawing,
    color = WhspTheme.colors.bgCanvas,
    fade = WhspTheme.spacing.four,
)

/**
 * Draws a vertical scrim of [color] covering the top of [insets] and fading to transparent across [fade] below it.
 * Draws nothing when the top inset is zero.
 */
internal fun Modifier.statusBarScrim(insets: WindowInsets, color: Color, fade: Dp): Modifier = drawWithContent {
    drawContent()
    val topPx = insets.getTop(this).toFloat()
    if (topPx <= 0f) return@drawWithContent
    val totalHeight = topPx + fade.toPx()
    val stop = topPx / totalHeight
    drawRect(
        brush = Brush.verticalGradient(
            0f to color,
            stop to color,
            1f to color.copy(alpha = 0f),
            startY = 0f,
            endY = totalHeight,
        ),
        size = Size(size.width, totalHeight),
    )
}
