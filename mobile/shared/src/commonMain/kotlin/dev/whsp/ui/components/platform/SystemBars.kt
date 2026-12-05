package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable

/** Draws the system's status and navigation bars clear, with icons that read on the theme showing: light on [dark], else dark. */
@Composable
expect fun SystemBars(dark: Boolean)
