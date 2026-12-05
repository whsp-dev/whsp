package dev.whsp.ui.account

import androidx.compose.runtime.Immutable
import dev.whsp.ui.common.UiMessage

/** Deleting the account: who is signed in, whether the deletion is under way, and why it was refused. */
@Immutable
data class DeleteAccountUiState(val email: String = "", val busy: Boolean = false, val error: UiMessage? = null)
