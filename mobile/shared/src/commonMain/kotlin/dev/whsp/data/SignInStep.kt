package dev.whsp.data

/** How far a sign-in, unlock or sign-up has got, for the progress it shows: PBKDF2's 600,000 rounds take seconds on a slow phone. */
enum class SignInStep {
    /** PBKDF2 and HKDF on this device: the slow part. */
    DerivingKeys,

    /** The server checks the `auth_key` (or makes the account). */
    Checking,

    /** The vault's key is unwrapped and the vault decrypted, here. */
    Opening,
}
