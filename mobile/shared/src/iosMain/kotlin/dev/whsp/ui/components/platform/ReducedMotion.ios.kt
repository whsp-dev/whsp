package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification

/** Settings, Accessibility, Motion, Reduce Motion, followed while the app runs: one observer for the process, however many read it. */
private object ReduceMotion {
    var enabled by mutableStateOf(UIAccessibilityIsReduceMotionEnabled())
        private set

    init {
        NSNotificationCenter.defaultCenter.addObserverForName(
            UIAccessibilityReduceMotionStatusDidChangeNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ -> enabled = UIAccessibilityIsReduceMotionEnabled() }
    }
}

@Composable
internal actual fun rememberReducedMotion(): Boolean = ReduceMotion.enabled
