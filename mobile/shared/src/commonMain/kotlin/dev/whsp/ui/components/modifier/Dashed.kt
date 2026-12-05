package dev.whsp.ui.components.modifier

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.whsp.ui.theme.WhspGeometry

/** A CSS `border-dashed` on every side, inside the box, with the content inset by it. */
internal fun Modifier.dashedFrame(color: Color): Modifier = drawBehind {
    val w = WhspGeometry.borderWidth.toPx()
    dashedLine(color, Offset(0f, w / 2), Offset(size.width, w / 2))
    dashedLine(color, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2))
    dashedLine(color, Offset(w / 2, 0f), Offset(w / 2, size.height))
    dashedLine(color, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height))
}.padding(WhspGeometry.borderWidth)

/** A dashed divider along the bottom (`border-b border-dashed`), the content inset by it. */
internal fun Modifier.dashedBottom(color: Color): Modifier = drawBehind {
    val w = WhspGeometry.borderWidth.toPx()
    dashedLine(color, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2))
}.padding(bottom = WhspGeometry.borderWidth)

/** A dashed divider along the top (`border-t border-dashed`), the content inset by it. */
internal fun Modifier.dashedTop(color: Color): Modifier = drawBehind {
    val w = WhspGeometry.borderWidth.toPx()
    dashedLine(color, Offset(0f, w / 2), Offset(size.width, w / 2))
}.padding(top = WhspGeometry.borderWidth)

// Measured: Chromium draws a 1 px dashed border as 3 px dashes with 2 px gaps (WebKit leaves 3 px gaps); the same here, in dp.
private const val DASH = 3f
private const val GAP = 2f

private fun DrawScope.dashedLine(color: Color, from: Offset, to: Offset) {
    val width = WhspGeometry.borderWidth.toPx()
    drawLine(
        color = color,
        start = from,
        end = to,
        strokeWidth = width,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH * width, GAP * width)),
    )
}
