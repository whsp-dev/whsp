package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenNotificationSettingsURLString
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private class IosNotificationSettings : NotificationSettings {
    override var enabled: Boolean? by mutableStateOf(null)

    // iOS asks once. Calf reports a rationale after a refusal all the same, and its request then shows nothing.
    override val asksAgain = false

    // The answer comes on a queue of the system's; the state is written on the main thread.
    fun refresh() {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
            val allowed = settings?.authorizationStatus in ALLOWED
            dispatch_async(dispatch_get_main_queue()) { enabled = allowed }
        }
    }

    // This app's page in the Settings app, its notifications showing.
    override fun open() {
        val url = NSURL.URLWithString(UIApplicationOpenNotificationSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }
}

private val ALLOWED = setOf(UNAuthorizationStatusAuthorized, UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral)

@Composable
actual fun rememberNotificationSettings(): NotificationSettings {
    val settings = remember { IosNotificationSettings() }
    // Back from the Settings app, the switch may have moved.
    LifecycleResumeEffect(settings) {
        settings.refresh()
        onPauseOrDispose { }
    }
    return settings
}
