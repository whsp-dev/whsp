package dev.whsp.data

import dev.whsp.ui.theme.ThemeChoice
import platform.Foundation.NSUserDefaults

/** [Preferences] in the app's user defaults. */
class UserDefaultsPreferences : Preferences {
    private val defaults = NSUserDefaults.standardUserDefaults

    override var email: String?
        get() = defaults.stringForKey(EMAIL)
        set(value) = if (value == null) defaults.removeObjectForKey(EMAIL) else defaults.setObject(value, EMAIL)

    override var theme: ThemeChoice
        get() = ThemeChoice.entries.firstOrNull { it.name == defaults.stringForKey(THEME) } ?: ThemeChoice.System
        set(value) = defaults.setObject(value.name, THEME)

    override var notificationsAsked: Boolean
        get() = defaults.boolForKey(NOTIFICATIONS_ASKED)
        set(value) = defaults.setBool(value, NOTIFICATIONS_ASKED)

    override var notificationsCardHidden: Boolean
        get() = defaults.boolForKey(NOTIFICATIONS_CARD_HIDDEN)
        set(value) = defaults.setBool(value, NOTIFICATIONS_CARD_HIDDEN)

    override var changesSeen: String?
        get() = defaults.stringForKey(CHANGES_SEEN)
        set(value) = if (value == null) defaults.removeObjectForKey(CHANGES_SEEN) else defaults.setObject(value, CHANGES_SEEN)

    override var deviceId: String?
        get() = defaults.stringForKey(DEVICE_ID)
        set(value) = if (value == null) defaults.removeObjectForKey(DEVICE_ID) else defaults.setObject(value, DEVICE_ID)

    override var pushRegisteredFor: String?
        get() = defaults.stringForKey(PUSH_REGISTERED_FOR)
        set(value) = if (value == null) defaults.removeObjectForKey(PUSH_REGISTERED_FOR) else defaults.setObject(value, PUSH_REGISTERED_FOR)

    override var pushAddress: String?
        get() = defaults.stringForKey(PUSH_ADDRESS)
        set(value) = if (value == null) defaults.removeObjectForKey(PUSH_ADDRESS) else defaults.setObject(value, PUSH_ADDRESS)

    override var pushRegisteredAtMs: Long
        get() = defaults.integerForKey(PUSH_REGISTERED_AT_MS)
        set(value) = defaults.setInteger(value, PUSH_REGISTERED_AT_MS)

    private companion object {
        const val EMAIL = "whsp.email"
        const val THEME = "whsp.theme"
        const val NOTIFICATIONS_ASKED = "whsp.notifications_asked"
        const val NOTIFICATIONS_CARD_HIDDEN = "whsp.notifications_card_hidden"
        const val CHANGES_SEEN = "whsp.changes_seen"
        const val DEVICE_ID = "whsp.device_id"
        const val PUSH_REGISTERED_FOR = "whsp.push_registered_for"
        const val PUSH_REGISTERED_AT_MS = "whsp.push_registered_at_ms"
        const val PUSH_ADDRESS = "whsp.push_address"
    }
}
