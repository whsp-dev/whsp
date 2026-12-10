package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import platform.Foundation.NSTimer
import platform.UIKit.UIPasteboard

@Composable
internal actual fun clipboardChanges(): Int = if (onMac) ClipboardChanges.count else 0

// The clipboard's changes, from UIPasteboard's changeCount, looked at each second: iOS tells an app of no change made elsewhere, and
// on a Mac the app stays active while another one is in front, so there is no moment to look at it instead. Reading the count
// reads nothing from the clipboard.
private object ClipboardChanges {
    var count by mutableIntStateOf(0)
        private set
    private var seen = UIPasteboard.generalPasteboard.changeCount

    init {
        NSTimer.scheduledTimerWithTimeInterval(INTERVAL_S, repeats = true) {
            val now = UIPasteboard.generalPasteboard.changeCount
            if (now != seen) {
                seen = now
                count++
            }
        }
    }
}

private const val INTERVAL_S = 1.0
