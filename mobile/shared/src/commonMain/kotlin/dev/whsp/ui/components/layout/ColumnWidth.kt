package dev.whsp.ui.components.layout

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max

/**
 * The widest the app's one column gets: the web app's `max-w-lg` (32rem), so a screen in one column looks the same in both on a
 * wide window. A screen in one column, the inbox on its own and a sheet keep to it, centred; on a phone it's wider than the screen.
 */
val ColumnMax = 512.dp

/** The gutter either side that centres a column of at most [ColumnMax] in [width], never narrower than [min]. */
fun columnGutter(width: Dp, min: Dp): Dp = max(min, (width - ColumnMax) / 2)
