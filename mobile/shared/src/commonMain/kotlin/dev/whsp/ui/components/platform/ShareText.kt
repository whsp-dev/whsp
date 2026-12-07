package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect

/**
 * Hands [text] to the system's share sheet: Android's chooser, iOS's activity sheet, which on an iPad pops over [anchor] (the
 * button pressed, in the window's pixels). Only what a person may give away is shared: a publish key, a `whsp pub` line.
 */
@Composable
expect fun rememberShareText(): (text: String, anchor: Rect) -> Unit
