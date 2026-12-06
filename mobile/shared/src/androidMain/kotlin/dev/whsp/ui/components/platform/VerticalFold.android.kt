package dev.whsp.ui.components.platform

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

// Jetpack WindowManager reports the folds that cross the activity's window, in its coordinates: the app draws edge to edge, so
// they're the root's too. A fold is reported flat or half open alike: either way there's a crease the panes shouldn't straddle.
@Composable
internal actual fun rememberVerticalFold(): VerticalFold? {
    val activity = LocalActivity.current ?: return null
    val layouts = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
    val layout by layouts.collectAsStateWithLifecycle(initialValue = null)
    val fold =
        layout?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull { it.orientation == FoldingFeature.Orientation.VERTICAL }
            ?: return null
    return with(LocalDensity.current) { VerticalFold(fold.bounds.left.toDp(), fold.bounds.right.toDp()) }
}
