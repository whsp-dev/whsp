package dev.whsp.data

import dev.whsp.ui.theme.ThemeChoice

/**
 * What the app remembers that isn't secret, in the platform's ordinary preferences: the email a locked account opens with, and the
 * theme picked on this phone. Never a key or a token: those go in the [SecretStore].
 */
interface Preferences {
    var email: String?
    var theme: ThemeChoice
}
