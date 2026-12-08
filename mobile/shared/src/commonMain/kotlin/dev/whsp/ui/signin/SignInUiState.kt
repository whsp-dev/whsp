package dev.whsp.ui.signin

import androidx.compose.runtime.Immutable
import dev.whsp.data.SignInStep
import dev.whsp.ui.common.UiMessage

/**
 * The sign-in screen: a full sign-in, or an unlock of [lockedEmail]'s account with the password alone. [expired]: the server ended
 * the session. [deleted]: this phone just deleted the account. [step] while it works. [emailError] and [passwordError] say why
 * that field won't do, under it; [error] is why the sign-in was refused or failed, under the form.
 */
@Immutable
data class SignInUiState(
    val lockedEmail: String? = null,
    val expired: Boolean = false,
    val deleted: Boolean = false,
    val step: SignInStep? = null,
    val emailError: UiMessage? = null,
    val passwordError: UiMessage? = null,
    val error: UiMessage? = null,
) {
    val busy: Boolean get() = step != null
}
