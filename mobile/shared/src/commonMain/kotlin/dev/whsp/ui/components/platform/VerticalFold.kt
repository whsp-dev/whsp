package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp

/**
 * A fold running from the top of the window to the bottom, as on a book-style foldable held open: from [start] to [end], in dp
 * from the window's left edge. A seamless fold has no width ([start] is [end]); a hinge between two screens has one.
 */
@Immutable
data class VerticalFold(val start: Dp, val end: Dp)

/** The fold that crosses the window from top to bottom, if the device has one and the window spans it; null everywhere else. */
@Composable
internal expect fun rememberVerticalFold(): VerticalFold?
