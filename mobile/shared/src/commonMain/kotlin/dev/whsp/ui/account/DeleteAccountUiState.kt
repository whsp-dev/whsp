package dev.whsp.ui.account

import androidx.compose.runtime.Immutable
import dev.whsp.ui.common.UiMessage

/**
 * Deleting the account: who is signed in, whether the deletion is under way, [passwordError] when the password is missing or
 * wrong (under the field), and [error] when it failed for another reason (under the form). [renews] says the account has a Pro
 * subscription that renews, which deleting the account doesn't cancel: a warning first, with no link and no price.
 */
@Immutable
data class DeleteAccountUiState(
    val email: String = "",
    val busy: Boolean = false,
    val passwordError: UiMessage? = null,
    val error: UiMessage? = null,
    val renews: Boolean = false,
)
