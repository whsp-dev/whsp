package dev.whsp.data

import dev.whsp.ui.theme.ThemeChoice

/**
 * What the app remembers that isn't secret, in the platform's ordinary preferences: the email a locked account opens with, the
 * theme picked on this phone, how far asking for notifications has gone,
 * and this install's push registration. Never a key or a token: those go in the [SecretStore].
 */
interface Preferences {
    var email: String?
    var theme: ThemeChoice

    /** The system has been asked to let the app post notifications (it asks once by itself). */
    var notificationsAsked: Boolean

    /** "Not now" on the inbox's notifications card: it isn't shown again. */
    var notificationsCardHidden: Boolean

    /** This install's device id (docs/PROTOCOL.md §4, Devices), made once and kept. */
    var deviceId: String?

    /** The account and muted topics this device was last registered for, and when; cleared when the session ends. */
    var pushRegisteredFor: String?
    var pushRegisteredAtMs: Long
}
