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

    private companion object {
        const val FILE = "whsp"
        const val EMAIL = "email"
        const val THEME = "theme"
    }
}
