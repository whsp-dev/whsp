package dev.whsp.ui.inbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohamedrejeb.calf.permissions.ExperimentalPermissionsApi
import com.mohamedrejeb.calf.permissions.Notification
import com.mohamedrejeb.calf.permissions.Permission
import com.mohamedrejeb.calf.permissions.PermissionState
import com.mohamedrejeb.calf.permissions.rememberPermissionState
import com.mohamedrejeb.calf.permissions.shouldShowRationale
import dev.whsp.data.AppSettings
import dev.whsp.ui.components.platform.NotificationSettings
import dev.whsp.ui.components.platform.rememberNotificationSettings

/** Where asking for notifications stands on the inbox: the card to show, if any, and what its button does. */
@Stable
class NotificationPrompt internal constructor(
    val ask: NotificationAsk?,
    @OptIn(ExperimentalPermissionsApi::class) private val permission: PermissionState,
    private val settings: NotificationSettings,
) {
    /** Asks the system again while it will, else opens its settings for the app. */
    @OptIn(ExperimentalPermissionsApi::class)
    fun turnOn() = if (ask == NotificationAsk.Ask) permission.launchPermissionRequest() else settings.open()
}

/**
 * Asks to post notifications the first time the inbox opens (Android 13 and later, and iOS, through Calf); after a refusal, the
 * inbox's card explains why and asks again while the system lets it (iOS never does), then points to the system's settings.
 * Whether notifications are on comes from the system each time the screen comes back, so turning them on in its settings hides
 * the card.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun rememberNotificationPrompt(settings: AppSettings): NotificationPrompt {
    val system = rememberNotificationSettings()
    val asked by settings.notificationsAsked.collectAsStateWithLifecycle()
    val hidden by settings.notificationsCardHidden.collectAsStateWithLifecycle()
    val permission = rememberPermissionState(Permission.Notification) { settings.notificationsAsked() }
    LaunchedEffect(system.enabled) {
        val enabled = system.enabled ?: return@LaunchedEffect
        if (!asked && !enabled) {
            permission.launchPermissionRequest()
        } else if (!asked) {
            settings.notificationsAsked()
        }
    }
    val rationale = system.asksAgain && permission.status.shouldShowRationale
    val ask = notificationAsk(system.enabled, asked, hidden, rationale)
    return NotificationPrompt(ask, permission, system)
}
