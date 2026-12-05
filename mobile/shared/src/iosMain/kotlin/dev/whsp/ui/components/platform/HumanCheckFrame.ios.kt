package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier

// iOS is declared, not developed (docs/MOBILE.md, decision 7): there is no web view here yet, so the check never passes.
@Composable
actual fun HumanCheckFrame(pageUrl: String, onEvent: (HumanCheckEvent) -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(onEvent)
    LaunchedEffect(pageUrl) { latest(HumanCheckEvent.Failed) }
}

// Nothing to start: there is no web view on iOS yet.
@Composable
actual fun PrepareHumanCheck() = Unit
