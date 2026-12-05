package dev.whsp.ui.components.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.whsp.ui.theme.WhspTheme

// The mark's master is design/logo/whsp-mark-dark.svg: a 32-unit grid, a 2.5-unit stroke, fading to 45 % along its length.
private const val GRID = 32f
private const val STROKE = 2.5f
private const val FADE = 0.45f
private const val FADE_START = 4f
private const val FADE_END = 28f
private const val MITER = 10f
private val Points = listOf(4f to 9f, 9f to 23f, 14f to 11f, 19f to 21f, 23.5f to 14f, 27.5f to 18.5f)

/** The whsp mark alone: a `w` drawn as a sound wave that fades out, in phosphor (`Logo.svelte`'s svg, `size-6`). */
@Composable
fun LogoMark(modifier: Modifier = Modifier) {
    val accent = WhspTheme.colors.accent
    Canvas(modifier.size(24.dp)) {
        val unit = size.width / GRID
        val path =
            Path().apply {
                Points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * unit, y * unit) else lineTo(x * unit, y * unit) }
            }
        drawPath(
            path = path,
            brush =
            Brush.linearGradient(
                colors = listOf(accent, accent.copy(alpha = FADE)),
                start = Offset(FADE_START * unit, 0f),
                end = Offset(FADE_END * unit, 0f),
            ),
            style = Stroke(width = STROKE * unit, miter = MITER, join = StrokeJoin.Miter),
        )
    }
}
