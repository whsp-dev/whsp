package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable

// iOS is declared, not developed (docs/MOBILE.md, decision 7): the status bar follows the system.
@Composable
actual fun SystemBars(dark: Boolean) = Unit
