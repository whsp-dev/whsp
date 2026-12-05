package dev.whsp.ui.signin

import androidx.compose.runtime.Immutable
import dev.whsp.data.SignInStep
import dev.whsp.ui.common.UiMessage

/**
 * The sign-in screen: a full sign-in, or an unlock of [lockedEmail]'s account with the password alone. [expired]: the server ended
 * the session. [deleted]: this phone just deleted the account. [step] while it works, [error] when it was refused.
 */
@Immutable
data class SignInUiState(
    val lockedEmail: String? = null,
    val expired: Boolean = false,
    val deleted: Boolean = false,
    val step: SignInStep? = null,
    val error: UiMessage? = null,
) {
    val busy: Boolean get() = step != null
}
