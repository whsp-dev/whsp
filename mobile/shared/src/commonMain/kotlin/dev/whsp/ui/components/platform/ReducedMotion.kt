package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable

/**
 * Whether the reader asked for less motion (Android's "Remove animations", iOS's "Reduce Motion"). Like the web's
 * `motion-safe`, the cursor stops blinking and the spinner stops spinning; nothing else moves on its own.
 */
@Composable
internal expect fun rememberReducedMotion(): Boolean
