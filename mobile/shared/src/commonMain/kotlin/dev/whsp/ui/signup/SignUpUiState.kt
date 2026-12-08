package dev.whsp.ui.signup

import androidx.compose.runtime.Immutable
import dev.whsp.data.SignInStep
import dev.whsp.ui.common.UiMessage

/** The sign-up screen, which first asks the server how it signs people up (`GET /v1/config`). */
@Immutable
sealed interface SignUpUiState {
    data object Loading : SignUpUiState

    /** The server couldn't say: [message], and a way to ask again. */
    data class Error(val message: UiMessage) : SignUpUiState

    /** This server takes no sign-ups. */
    data object Closed : SignUpUiState

    /**
     * The form. [humanCheckUrl] is the server's human check page when it asks for one, and [humanCheckAttempt] counts fresh checks
     * (a pass works once, so a refused sign-up asks for a new one). [checkPassed] once it passed, [checkFailed] when it couldn't load.
     * [emailError] and [passwordError] say why that field won't do, under it; [error] why the sign-up failed, under the form.
     */
    data class Ready(
        val humanCheckUrl: String? = null,
        val humanCheckAttempt: Int = 0,
        val checkPassed: Boolean = false,
        val checkFailed: Boolean = false,
        val step: SignInStep? = null,
        val emailError: UiMessage? = null,
        val passwordError: UiMessage? = null,
        val error: UiMessage? = null,
    ) : SignUpUiState {
        val busy: Boolean get() = step != null

        /** Whether the form waits for the human check before it can be sent. */
        val awaitingCheck: Boolean get() = humanCheckUrl != null && !checkPassed
    }
}
