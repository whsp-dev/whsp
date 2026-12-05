package dev.whsp.data

/** The vault or its key didn't open on this device (written wrong, or not a whsp vault): nothing is kept. */
class VaultUnreadable(cause: Throwable) : Exception(cause)
