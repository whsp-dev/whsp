package dev.whsp.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch

/**
 * The web's `focus-visible` ring: a square line of [width] just outside the element (or just inside it, [inset]), drawn only while
 * it has focus from a keyboard or a switch, never on a tap. No ripple: a press shows in the component's own colours (design/LANGUAGE.md, States).
 */
class FocusRingIndication(private val color: Color, private val width: Dp = WhspGeometry.borderWidth, private val inset: Boolean = false) :
    IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusRingNode(interactionSource, color, width, inset)

    override fun equals(other: Any?): Boolean = other is FocusRingIndication && other.color == color && other.width == width && other.inset == inset

    override fun hashCode(): Int = (31 * color.hashCode() + width.hashCode()) * 31 + inset.hashCode()
}

private class FocusRingNode(private val interactionSource: InteractionSource, private val color: Color, private val width: Dp, private val inset: Boolean) :
    Modifier.Node(),
    DrawModifierNode {
    private var focused = false

    override fun onAttach() {
        coroutineScope.launch {
            val focuses = mutableListOf<FocusInteraction.Focus>()
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> focuses.add(interaction)
                    is FocusInteraction.Unfocus -> focuses.remove(interaction.focus)
                }
                val now = focuses.isNotEmpty()
                if (now != focused) {
                    focused = now
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused) {
            val stroke = width.toPx()
            // Outside the box, as a box-shadow ring; or just inside it, as `ring-inset`.
            val edge = if (inset) stroke / 2 else -stroke / 2
            drawRect(
                color = color,
                topLeft = Offset(edge, edge),
                size = Size(size.width - 2 * edge, size.height - 2 * edge),
                style = Stroke(stroke),
            )
        }
    }
}
