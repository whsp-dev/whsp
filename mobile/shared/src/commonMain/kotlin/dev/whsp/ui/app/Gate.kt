package dev.whsp.ui.app

import dev.whsp.data.SessionState

/** The part of the app the session allows, each with its own first screen ([root]). */
enum class Gate(val root: AppKey?) {
    /** Reading the keystore: nothing to show yet. */
    Starting(null),
    SignedOut(AppKey.SignIn),
    Recovery(AppKey.RecoveryKey),
    SignedIn(AppKey.Home),
}

/** Which [Gate] a session state opens. */
fun SessionState.gate(): Gate = when (this) {
    SessionState.Starting -> Gate.Starting
    is SessionState.SignedOut, is SessionState.Locked -> Gate.SignedOut
    is SessionState.Unlocked -> if (recoveryKey != null) Gate.Recovery else Gate.SignedIn
}
