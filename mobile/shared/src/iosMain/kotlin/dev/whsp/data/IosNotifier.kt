package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.push.Interruption
import dev.whsp.push.NoticeInfo
import dev.whsp.push.noticeText
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.push_update
import dev.whsp.ui.resources.update_title
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jetbrains.compose.resources.getString
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationInterruptionLevel
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume

/**
 * [Notifier] on iOS (docs/IOS.md §2.4). A message that arrives by push is shown by the Notification Service Extension, not by the
 * app, which a push never wakes; so [show] is the same notification made here (one per message, its id in the `userInfo` the
 * extension writes too), for a message the app itself finds while it isn't showing, and it never shows a message the extension
 * already has. [cancel] takes down either's once the message is read or gone, which happens only while the app runs: a
 * notification can't come down by itself when its message expires, as Android's does.
 */
class IosNotifier(private val now: () -> Long, private val center: UNUserNotificationCenter = UNUserNotificationCenter.currentNotificationCenter()) : Notifier {
    override suspend fun show(message: OpenedMessage, topicName: String) {
        val expires = message.relay.expiresAtMs
        if (expires != null && expires <= now()) return
        if (delivered().any { it.messageId() == message.id }) return
        val text = noticeText(message.payload, topicName)
        val content = UNMutableNotificationContent().apply {
            setTitle(text.title)
            text.subtitle?.let(::setSubtitle)
            setBody(text.body)
            // One thread per topic, as the extension's.
            setThreadIdentifier(message.topicId)
            setUserInfo(
                buildMap<Any?, Any?> {
                    put(NoticeInfo.MESSAGE_ID, message.id)
                    put(NoticeInfo.TOPIC_ID, message.topicId)
                    if (expires != null) put(NoticeInfo.EXPIRES_AT_MS, expires)
                },
            )
            setInterruptionLevel(Interruption.of(message.relay.priority).level)
            if (message.relay.priority >= Interruption.SOUND_FROM) setSound(UNNotificationSound.defaultSound)
        }
        // Shown at once (no trigger); nothing shows while notifications are off for the app.
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(message.id, content, trigger = null)) { error ->
            if (error != null) log.w { "a notification wasn't shown (${error.domain} ${error.code})" }
        }
    }

    override suspend fun showUpdate() {
        val content = UNMutableNotificationContent().apply {
            setTitle(getString(Res.string.update_title))
            setBody(getString(Res.string.push_update))
            setUserInfo(mapOf<Any?, Any?>(NoticeInfo.UPDATE to true))
        }
        // The extension's are found by what they carry and go first; this one's identifier replaces its own.
        center.getDeliveredNotificationsWithCompletionHandler { shown ->
            val identifiers = shown.orEmpty().filterIsInstance<UNNotification>()
                .filter { it.request.content.userInfo[NoticeInfo.UPDATE] == true }
                .map { it.request.identifier }
            if (identifiers.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(identifiers)
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(NoticeInfo.UPDATE, content, trigger = null)) { error ->
                if (error != null) log.w { "the update notification wasn't shown (${error.domain} ${error.code})" }
            }
        }
    }

    override fun cancel(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val gone = ids.toSet()
        // The extension's notifications have identifiers of the system's making: found by the message id they carry.
        center.getDeliveredNotificationsWithCompletionHandler { shown ->
            val identifiers = shown.orEmpty().filterIsInstance<UNNotification>().filter { it.messageId() in gone }.map { it.request.identifier }
            if (identifiers.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(identifiers)
        }
    }

    private suspend fun delivered(): List<UNNotification> = suspendCancellableCoroutine { continuation ->
        center.getDeliveredNotificationsWithCompletionHandler { shown -> continuation.resume(shown.orEmpty().filterIsInstance<UNNotification>()) }
    }

    private companion object {
        val log = WhspLog.logger(LogTag.PUSH)
    }
}

/** The message a whsp notification shows, if it shows one: a push the extension couldn't read shows none. */
internal fun UNNotification.messageId(): String? = request.content.userInfo[NoticeInfo.MESSAGE_ID] as? String

private val Interruption.level: UNNotificationInterruptionLevel
    get() = when (this) {
        Interruption.Passive -> UNNotificationInterruptionLevel.UNNotificationInterruptionLevelPassive
        Interruption.Active -> UNNotificationInterruptionLevel.UNNotificationInterruptionLevelActive
        Interruption.TimeSensitive -> UNNotificationInterruptionLevel.UNNotificationInterruptionLevelTimeSensitive
    }
