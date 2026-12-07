package dev.whsp.ui.inbox

/** What the inbox's notifications card asks for, when notifications are off. */
enum class NotificationAsk {
    /** The system will still ask: the card's button asks it. */
    Ask,

    /** The system won't ask again (refused twice, or turned off in its settings): the card's button opens them. */
    Settings,
}

/**
 * The card to show, if any: none while notifications are on or unchecked (`null`), after "Not now", or before the system has asked
 * once (the inbox asks it by itself the first time); after a refusal, [Ask] while the system will still ask ([rationale]), else
 * [Settings].
 */
fun notificationAsk(enabled: Boolean?, asked: Boolean, hidden: Boolean, rationale: Boolean): NotificationAsk? = when {
    enabled != false || hidden || !asked -> null
    rationale -> NotificationAsk.Ask
    else -> NotificationAsk.Settings
}
