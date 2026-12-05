package dev.whsp.ui.recovery

import androidx.compose.runtime.Immutable
import dev.whsp.ui.common.UiMessage

/** The recovery key, shown once right after sign-up, for [email]; [error] when what was typed back isn't how it ends. */
@Immutable
data class RecoveryKeyUiState(val email: String = "", val recoveryKey: String = "", val error: UiMessage? = null)
