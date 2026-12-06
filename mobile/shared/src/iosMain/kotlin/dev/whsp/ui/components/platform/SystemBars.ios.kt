package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.uikit.LocalUIViewController
import dev.whsp.ios.StatusBar

// The status bar's icons follow the theme the app shows: the window's root (StatusBarHost) reads its style from StatusBar.
@Composable
actual fun SystemBars(dark: Boolean) {
    val controller = LocalUIViewController.current
    LaunchedEffect(controller, dark) {
        StatusBar.dark = dark
        (controller.view.window?.rootViewController ?: controller).setNeedsStatusBarAppearanceUpdate()
    }
}
