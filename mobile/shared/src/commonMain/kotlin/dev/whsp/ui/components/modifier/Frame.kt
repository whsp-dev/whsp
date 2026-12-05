package dev.whsp.ui.components.modifier

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import dev.whsp.ui.theme.WhspGeometry

// The web's borders, drawn the CSS way: inside the box, each side its own width and colour, the content inset by them.

/**
 * A CSS border: [color] on every side at the hairline width, with the top ([top], [topWidth]) and the left ([left], [leftWidth])
 * overridable for the 2 px accent rule. The content sits inside the border, as a CSS box's does.
 */
internal fun Modifier.frame(
    color: Color,
    top: Color = color,
    topWidth: Dp = WhspGeometry.borderWidth,
    left: Color = color,
    leftWidth: Dp = WhspGeometry.borderWidth,
): Modifier = drawBehind {
    val hairline = WhspGeometry.borderWidth.toPx()
    val topPx = topWidth.toPx()
    val leftPx = leftWidth.toPx()
    drawRect(color, Offset(size.width - hairline, 0f), Size(hairline, size.height))
    drawRect(color, Offset(0f, size.height - hairline), Size(size.width, hairline))
    drawRect(left, Offset.Zero, Size(leftPx, size.height))
    drawRect(top, Offset.Zero, Size(size.width, topPx))
}.padding(start = leftWidth, top = topWidth, end = WhspGeometry.borderWidth, bottom = WhspGeometry.borderWidth)

/** A solid hairline along the start edge (`border-l`), the content inset by it. */
internal fun Modifier.startHairline(color: Color): Modifier = drawBehind {
    drawRect(color, Offset.Zero, Size(WhspGeometry.borderWidth.toPx(), size.height))
}.padding(start = WhspGeometry.borderWidth)
