package dev.whsp.data

import dev.whsp.ui.theme.ThemeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * This phone's own settings, kept in [preferences] and followed live: the theme (System, Light or Dark, System by default), and how
 * far asking for notifications has gone.
 */
class AppSettings(private val preferences: Preferences) {
    private val mutableTheme = MutableStateFlow(preferences.theme)
    val theme: StateFlow<ThemeChoice> = mutableTheme.asStateFlow()

    private val mutableAsked = MutableStateFlow(preferences.notificationsAsked)
    val notificationsAsked: StateFlow<Boolean> = mutableAsked.asStateFlow()

    private val mutableCardHidden = MutableStateFlow(preferences.notificationsCardHidden)
    val notificationsCardHidden: StateFlow<Boolean> = mutableCardHidden.asStateFlow()

    fun notificationsAsked() {
        preferences.notificationsAsked = true
        mutableAsked.value = true
    }

    fun hideNotificationsCard() {
        preferences.notificationsCardHidden = true
        mutableCardHidden.value = true
    }

    fun setTheme(choice: ThemeChoice) {
        preferences.theme = choice
        mutableTheme.value = choice
    }
}
