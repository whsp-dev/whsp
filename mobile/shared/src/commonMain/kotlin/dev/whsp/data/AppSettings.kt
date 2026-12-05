package dev.whsp.data

import dev.whsp.ui.theme.ThemeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** This phone's own settings, kept in [preferences] and followed live: the theme (System, Light or Dark, System by default). */
class AppSettings(private val preferences: Preferences) {
    private val mutableTheme = MutableStateFlow(preferences.theme)
    val theme: StateFlow<ThemeChoice> = mutableTheme.asStateFlow()

    fun setTheme(choice: ThemeChoice) {
        preferences.theme = choice
        mutableTheme.value = choice
    }
}
