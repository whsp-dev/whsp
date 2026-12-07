package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable

/**
 * Whether this app may post notifications (or `null` until the system has answered), read again each time the screen comes back,
 * and a way to the system's own settings.
 */
@Stable
interface NotificationSettings {
    val enabled: Boolean?

    fun open()
}

/** The platform's notification settings for this app, kept current while the screen is showing. */
@Composable
expect fun rememberNotificationSettings(): NotificationSettings
