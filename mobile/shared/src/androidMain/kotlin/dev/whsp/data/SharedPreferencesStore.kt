package dev.whsp.data

import android.content.Context

/** [Preferences] in the app's own shared preferences, which hold nothing secret. */
class SharedPreferencesStore(context: Context) : Preferences {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var email: String?
        get() = prefs.getString(EMAIL, null)
        set(value) = prefs.edit().apply { if (value == null) remove(EMAIL) else putString(EMAIL, value) }.apply()

    private companion object {
        const val FILE = "whsp"
        const val EMAIL = "email"
    }
}
