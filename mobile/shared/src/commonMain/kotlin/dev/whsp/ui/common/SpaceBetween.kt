package dev.whsp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/**
 * Space between, at least [gap] apart (the web's `flex-wrap justify-between gap-x-*`): in a FlowRow the gap decides when the last
 * item wraps, so two items never touch, and one left alone on its line starts it.
 */
fun spaceBetween(gap: Dp): Arrangement.Horizontal = object : Arrangement.Horizontal {
    override val spacing: Dp = gap

    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) =
        with(Arrangement.SpaceBetween) { arrange(totalSize, sizes, layoutDirection, outPositions) }
}
