package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationOpenNotificationSettingsURLString
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Whether notifications are allowed, for the whole process. iOS answers only asynchronously, so a screen asking afresh would show
 * nothing for a moment: this starts from the last answer it saw (kept in the user defaults) and asks again each time the app comes
 * to the foreground ([watchNotificationSettings]), so Settings has the answer before it opens.
 */
private object IosNotificationSettings : NotificationSettings {
    private val defaults = NSUserDefaults.standardUserDefaults

    override var enabled: Boolean? by mutableStateOf(
        if (defaults.objectForKey(LAST_KNOWN) == null) null else defaults.boolForKey(LAST_KNOWN),
    )
        private set

    // iOS asks once. Calf reports a rationale after a refusal all the same, and its request then shows nothing.
    override val asksAgain = false

    private var watching = false

    /** Asks now, and again each time the app becomes active (back from the Settings app, the switch may have moved). */
    fun watch() {
        if (watching) return
        watching = true
        NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
            refresh()
        }
        refresh()
    }

    // The answer comes on a queue of the system's; the state is written on the main thread.
    fun refresh() {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
            val allowed = settings?.authorizationStatus in ALLOWED
            dispatch_async(dispatch_get_main_queue()) {
                enabled = allowed
                defaults.setBool(allowed, LAST_KNOWN)
            }
        }
    }

    // This app's page in the Settings app, its notifications showing.
    override fun open() {
        val url = NSURL.URLWithString(UIApplicationOpenNotificationSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }

    private const val LAST_KNOWN = "whsp.notifications_enabled"
}

/** Starts asking iOS whether notifications are allowed, now and each time the app becomes active; called once at launch. */
internal fun watchNotificationSettings() = IosNotificationSettings.watch()

private val ALLOWED = setOf(UNAuthorizationStatusAuthorized, UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral)

@Composable
actual fun rememberNotificationSettings(): NotificationSettings {
    // A permission granted from the app's own prompt changes nothing the foreground sees: ask again as the screen shows.
    LifecycleResumeEffect(IosNotificationSettings) {
        IosNotificationSettings.refresh()
        onPauseOrDispose { }
    }
    return IosNotificationSettings
}
