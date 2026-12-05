package dev.whsp.ui.components.modifier

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import dev.whsp.ui.theme.WhspGeometry

/** The web's `ring-1`: a line of [width] just outside the box, as a `box-shadow` draws it, over the content's neighbours. */
internal fun Modifier.ring(color: Color, width: Dp = WhspGeometry.borderWidth): Modifier = drawWithContent {
    drawContent()
    val stroke = width.toPx()
    drawRect(color, Offset(-stroke / 2, -stroke / 2), Size(size.width + stroke, size.height + stroke), style = Stroke(stroke))
}
