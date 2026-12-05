package dev.whsp.ui.recovery

/** How many characters from the end of the key the person types back to show they saved it (the web's `CONFIRM_CHARS`). */
const val CONFIRM_CHARS = 6

/** Whether [typed] is the last [CONFIRM_CHARS] characters of [recoveryKey], spaces around it ignored. */
fun confirmsRecoveryKey(recoveryKey: String, typed: String): Boolean = typed.trim() == recoveryKey.takeLast(CONFIRM_CHARS)
