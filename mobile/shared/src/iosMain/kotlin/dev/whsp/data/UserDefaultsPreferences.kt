package dev.whsp.data

import platform.Foundation.NSUserDefaults

/** [Preferences] in the app's user defaults. */
class UserDefaultsPreferences : Preferences {
    private val defaults = NSUserDefaults.standardUserDefaults

    override var email: String?
        get() = defaults.stringForKey(EMAIL)
        set(value) = if (value == null) defaults.removeObjectForKey(EMAIL) else defaults.setObject(value, EMAIL)

    private companion object {
        const val EMAIL = "whsp.email"
    }
}
