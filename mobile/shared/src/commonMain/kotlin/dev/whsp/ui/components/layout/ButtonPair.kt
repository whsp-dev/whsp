package dev.whsp.ui.components.layout

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.whsp.ui.theme.WhspTheme

/**
 * Buttons that share a row, each half of it, [gap] apart, as long as every label fits its half; in a language whose words don't,
 * they stack, each the full width, rather than cut a label short. A single button takes the whole width.
 */
@Composable
fun ButtonPair(modifier: Modifier = Modifier, gap: Dp = WhspTheme.spacing.two, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val space = gap.roundToPx()
        val half = (width - space * (measurables.size - 1)) / measurables.size.coerceAtLeast(1)
        val side = measurables.size > 1 && measurables.all { it.maxIntrinsicWidth(constraints.maxHeight) <= half }
        val each = if (side) half else width
        val placeables = measurables.map { it.measure(Constraints.fixedWidth(each)) }
        val height = if (side) placeables.maxOf { it.height } else placeables.sumOf { it.height } + space * (placeables.size - 1).coerceAtLeast(0)
        layout(width, height) {
            var offset = 0
            placeables.forEach {
                if (side) it.place(offset, 0) else it.place(0, offset)
                offset += (if (side) it.width else it.height) + space
            }
        }
    }
}
