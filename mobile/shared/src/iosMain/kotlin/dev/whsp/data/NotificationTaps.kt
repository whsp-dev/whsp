package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
import dev.whsp.ui.app.OpenRequests
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionNone
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/**
 * A notification's tap (docs/IOS.md §2.4): it opens the notification's message through [OpenRequests], as Android's does, from a
 * cold start too. A push never woke the app, so the message may not be in the cache yet: the inbox is synced first, and the
 * message opens once it's there.
 */
class NotificationTaps(private val session: Session, private val sync: InboxSource, private val requests: OpenRequests, private val scope: CoroutineScope) {
    /** Opens message [id], asked for from outside the app: after a sync, so a message only a push has shown is there to open. */
    fun open(id: String) {
        scope.launch {
            if (session.state.first { it != SessionState.Starting } is SessionState.Unlocked) {
                try {
                    sync.refresh()
                } catch (e: ServerRefusal) {
                    log.w(e) { "the sync before opening a notification's message was refused" }
                } catch (e: Unreachable) {
                    // Offline: the message opens if the cache has it, and is said to be gone if not.
                    log.i(e) { "the sync before opening a notification's message: no connection" }
                }
            }
            requests.open(id)
        }
    }
}

/**
 * The notification centre's delegate, which hands taps to [taps]. While the app is showing, a push shows nothing: the inbox has
 * the message already, live, as on Android ([PushWake]). The centre keeps its delegate weakly, so whoever sets this one keeps it.
 */
class NotificationDelegate(private val taps: NotificationTaps) :
    NSObject(),
    UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) = withCompletionHandler(UNNotificationPresentationOptionNone)

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        // A push the extension couldn't read names no message: the tap opens the app, where the inbox is.
        didReceiveNotificationResponse.notification.messageId()?.let(taps::open)
        withCompletionHandler()
    }
}

private val log = WhspLog.logger(LogTag.PUSH)
