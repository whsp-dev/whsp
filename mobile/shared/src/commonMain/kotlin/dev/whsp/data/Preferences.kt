package dev.whsp.data

/**
 * What the app remembers that isn't secret, in the platform's ordinary preferences: the email a locked account opens with. Never a
 * key or a token: those go in the [SecretStore].
 */
interface Preferences {
    var email: String?
}
