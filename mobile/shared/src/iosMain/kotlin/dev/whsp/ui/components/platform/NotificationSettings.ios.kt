package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

// iOS is declared, not developed (docs/MOBILE.md, decision 7).
@Composable
actual fun rememberNotificationSettings(): NotificationSettings = remember {
    object : NotificationSettings {
        override val enabled = false

        override fun open() = Unit
    }
}
