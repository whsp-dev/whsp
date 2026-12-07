package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController

// Presented from the controller showing the app, or what it already presents; on an iPad the sheet is a popover, which must
// point at something: the button, in points.
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberShareText(): (text: String, anchor: Rect) -> Unit {
    val root = LocalUIViewController.current
    val scale = LocalDensity.current.density
    return remember(root, scale) {
        { text, anchor ->
            var top = root
            while (true) top = top.presentedViewController ?: break
            val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
            sheet.popoverPresentationController?.let { popover ->
                popover.sourceView = root.view
                popover.sourceRect = CGRectMake(
                    (anchor.left / scale).toDouble(),
                    (anchor.top / scale).toDouble(),
                    (anchor.width / scale).toDouble(),
                    (anchor.height / scale).toDouble(),
                )
            }
            top.presentViewController(sheet, animated = true, completion = null)
        }
    }
}
