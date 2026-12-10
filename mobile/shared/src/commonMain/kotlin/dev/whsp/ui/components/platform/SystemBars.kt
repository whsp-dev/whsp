package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import dev.whsp.ui.theme.ThemeChoice

/**
 * Draws the system's status and navigation bars clear, with icons that read on the [theme] showing: light on dark, else dark. On
 * a Mac, the window's title bar follows the theme too.
 */
@Composable
expect fun SystemBars(theme: ThemeChoice)
