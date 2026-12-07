package dev.whsp.data

import android.content.Context
import dev.whsp.ui.theme.ThemeChoice

/** [Preferences] in the app's own shared preferences, which hold nothing secret. */
class SharedPreferencesStore(context: Context) : Preferences {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var email: String?
        get() = prefs.getString(EMAIL, null)
        set(value) = prefs.edit().apply { if (value == null) remove(EMAIL) else putString(EMAIL, value) }.apply()

    override var theme: ThemeChoice
        get() = ThemeChoice.entries.firstOrNull { it.name == prefs.getString(THEME, null) } ?: ThemeChoice.System
        set(value) = prefs.edit().putString(THEME, value.name).apply()

    override var notificationsAsked: Boolean
        get() = prefs.getBoolean(NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(NOTIFICATIONS_ASKED, value).apply()

    override var notificationsCardHidden: Boolean
        get() = prefs.getBoolean(NOTIFICATIONS_CARD_HIDDEN, false)
        set(value) = prefs.edit().putBoolean(NOTIFICATIONS_CARD_HIDDEN, value).apply()

    override var changesSeen: String?
        get() = prefs.getString(CHANGES_SEEN, null)
        set(value) = prefs.edit().apply { if (value == null) remove(CHANGES_SEEN) else putString(CHANGES_SEEN, value) }.apply()

    override var deviceId: String?
        get() = prefs.getString(DEVICE_ID, null)
        set(value) = prefs.edit().apply { if (value == null) remove(DEVICE_ID) else putString(DEVICE_ID, value) }.apply()

    override var pushRegisteredFor: String?
        get() = prefs.getString(PUSH_REGISTERED_FOR, null)
        set(value) = prefs.edit().apply { if (value == null) remove(PUSH_REGISTERED_FOR) else putString(PUSH_REGISTERED_FOR, value) }.apply()

    override var pushAddress: String?
        get() = prefs.getString(PUSH_ADDRESS, null)
        set(value) = prefs.edit().apply { if (value == null) remove(PUSH_ADDRESS) else putString(PUSH_ADDRESS, value) }.apply()

    override var pushRegisteredAtMs: Long
        get() = prefs.getLong(PUSH_REGISTERED_AT_MS, 0)
        set(value) = prefs.edit().putLong(PUSH_REGISTERED_AT_MS, value).apply()

    private companion object {
        const val FILE = "whsp"
        const val EMAIL = "email"
        const val THEME = "theme"
        const val NOTIFICATIONS_ASKED = "notifications_asked"
        const val NOTIFICATIONS_CARD_HIDDEN = "notifications_card_hidden"
        const val CHANGES_SEEN = "changes_seen"
        const val DEVICE_ID = "device_id"
        const val PUSH_REGISTERED_FOR = "push_registered_for"
        const val PUSH_REGISTERED_AT_MS = "push_registered_at_ms"
        const val PUSH_ADDRESS = "push_address"
    }
}
