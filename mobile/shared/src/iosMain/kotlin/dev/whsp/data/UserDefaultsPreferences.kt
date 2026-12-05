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

    private companion object {
        const val EMAIL = "whsp.email"
        const val THEME = "whsp.theme"
    }
}
