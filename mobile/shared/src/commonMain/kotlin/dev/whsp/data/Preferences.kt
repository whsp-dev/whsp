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

    /** The newest change log release this phone has shown (design/changelog.md); "" before the first, null when never set. */
    var changesSeen: String?

    /** This install's device id (docs/PROTOCOL.md §4, Devices), made once and kept. */
    var deviceId: String?

    /**
     * The account and muted topics this device was last registered for, the push address it gave (FCM's installation id: an
     * address, not a secret), and when; cleared when the session ends.
     */
    var pushRegisteredFor: String?
    var pushAddress: String?
    var pushRegisteredAtMs: Long
}
