package dev.whsp.push

import dev.whsp.core.NotificationPayload

/**
 * What a message's notification says on an iPhone, the twin of Android's (`AndroidNotifier`): the sender's title when it gave
 * one, with the topic's name under it, else the topic's name as the title; then the message's text.
 */
class NoticeText(val title: String, val subtitle: String?, val body: String)

/** The notification text of [payload], a message of the topic called [topicName]. */
fun noticeText(payload: NotificationPayload, topicName: String): NoticeText =
    NoticeText(payload.title ?: topicName, topicName.takeIf { payload.title != null }, payload.body)

/**
 * What a whsp notification carries in its `userInfo`, set by the extension and by the app's own: the message it shows and its
 * topic, so a tap opens it and the app can take it down, and when the message expires, so it comes down then. [BLOB] is the field
 * of a push that holds its encrypted body (docs/PROTOCOL.md §4, Push). [UPDATE] marks the one "Update whsp" notification, which
 * stands in for messages a version too old can't fetch (design/force-update.md), so each one replaces the last.
 */
object NoticeInfo {
    const val MESSAGE_ID = "whsp_message_id"
    const val TOPIC_ID = "whsp_topic_id"
    const val EXPIRES_AT_MS = "whsp_expires_at_ms"
    const val BLOB = "whsp"
    const val UPDATE = "whsp_update"
}

/** How far a message of each priority may interrupt on iOS, as the server says it in a push (docs/IOS.md §2.4, Priorities). */
enum class Interruption {
    Passive,
    Active,
    TimeSensitive,
    ;

    companion object {
        /** A notification of this priority and above makes a sound. */
        const val SOUND_FROM = 3

        @Suppress("MagicNumber") // The protocol's priorities.
        fun of(priority: Int): Interruption = when {
            priority >= 4 -> TimeSensitive
            priority >= 2 -> Active
            else -> Passive
        }
    }
}
