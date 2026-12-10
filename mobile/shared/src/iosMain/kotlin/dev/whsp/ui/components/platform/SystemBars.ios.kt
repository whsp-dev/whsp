package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.uikit.LocalUIViewController
import dev.whsp.ios.StatusBar
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.isDark
import platform.UIKit.UIUserInterfaceStyle

// The status bar's icons follow the theme the app shows: the window's root (StatusBarHost) reads its style from StatusBar.
@Composable
actual fun SystemBars(theme: ThemeChoice) {
    val dark = theme.isDark()
    val controller = LocalUIViewController.current
    LaunchedEffect(controller, dark) {
        StatusBar.dark = dark
        (controller.view.window?.rootViewController ?: controller).setNeedsStatusBarAppearanceUpdate()
    }
    // A Mac draws the iPad app's title bar itself, light or dark as the window looks, whatever the window's colour: a theme
    // picked in Settings sets the window's look. System leaves it unset, so the app goes on hearing when the Mac's changes.
    if (onMac) {
        LaunchedEffect(controller, theme) {
            controller.view.window?.overrideUserInterfaceStyle =
                when (theme) {
                    ThemeChoice.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                    ThemeChoice.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
                    ThemeChoice.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
                }
        }
    }
}
