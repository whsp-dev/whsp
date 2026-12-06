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

    private companion object {
        const val EMAIL = "whsp.email"
        const val THEME = "whsp.theme"
        const val NOTIFICATIONS_ASKED = "whsp.notifications_asked"
        const val NOTIFICATIONS_CARD_HIDDEN = "whsp.notifications_card_hidden"
    }
}
