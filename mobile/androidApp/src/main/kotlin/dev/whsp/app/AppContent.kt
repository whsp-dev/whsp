package dev.whsp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.theme.WhspTheme

// The app's screens, from sign-in on (docs/MOBILE.md, phase A); until they exist, the mark.
@Composable
internal fun AppContent() {
    WhspTheme {
        Box(Modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas), contentAlignment = Alignment.Center) { Logo() }
    }
}
