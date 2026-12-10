package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * [content] drawn [MAC_SCALE] times larger on a Mac, as it is everywhere else otherwise. A Mac shows the iPad app at the iPad's
 * point sizes, which read small at a desk, and has no zoom for it. The whole layout grows, not the text alone: fields and buttons
 * have fixed heights the text must keep fitting.
 */
@Composable
internal fun MacScale(content: @Composable () -> Unit) {
    if (!onMac) return content()
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * MAC_SCALE, density.fontScale), content = content)
}

private const val MAC_SCALE = 1.2f
