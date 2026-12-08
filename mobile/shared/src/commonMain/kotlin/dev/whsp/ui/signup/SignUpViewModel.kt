package dev.whsp.ui.signup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.data.AppConfig
import dev.whsp.data.Session
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.atLeast
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.components.platform.HumanCheckEvent
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sign_in_email_required
import dev.whsp.ui.resources.sign_up_password_short
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Sign-up as the web's page does it (web/src/routes/app/sign-up): the server's config first, then the form, the human check when
 * it asks for one, the keys made here, and the account made with them. Once it's made, the session holds the recovery key until
 * it's saved, and the app shows that screen. The human check's pass stays here only: it works once.
 */
class SignUpViewModel(private val session: Session, private val config: AppConfig, private val minBusyMs: Long = MIN_BUSY_MS) : ViewModel() {
    private val state = MutableStateFlow<SignUpUiState>(SignUpUiState.Loading)
    val uiState: StateFlow<SignUpUiState> = state.asStateFlow()

    private var captchaToken: String? = null

    init {
        load()
    }

    /** Asks the server again how it signs people up. */
    fun load() {
        state.value = SignUpUiState.Loading
        viewModelScope.launch {
            state.value = try {
                val serverConfig = session.config()
                when {
                    !serverConfig.allowSignup -> SignUpUiState.Closed
                    else -> SignUpUiState.Ready(humanCheckUrl = serverConfig.turnstileSiteKey?.let(::humanCheckUrl))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // No connection or a server that isn't whsp: the screen says so and offers to ask again.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                SignUpUiState.Error(errorMessage(e, Doing.SignUp))
            }
        }
    }

    fun onHumanCheck(event: HumanCheckEvent) {
        captchaToken = (event as? HumanCheckEvent.Passed)?.token
        ready { it.copy(checkPassed = event is HumanCheckEvent.Passed, checkFailed = event is HumanCheckEvent.Failed) }
    }

    fun onSubmit(email: String, password: String) {
        val form = state.value as? SignUpUiState.Ready ?: return
        if (form.busy) return
        val emailError = if (email.isBlank()) UiMessage(Res.string.sign_in_email_required) else null
        val passwordError =
            if (isLongEnough(password)) null else UiMessage(Res.string.sign_up_password_short, listOf(PASSWORD_MIN.toString()))
        ready { it.copy(emailError = emailError, passwordError = passwordError, error = null) }
        if (emailError != null || passwordError != null || form.awaitingCheck) return
        viewModelScope.launch {
            try {
                atLeast(minBusyMs) { session.signUp(email.trim(), password, captchaToken) { step -> ready { it.copy(step = step) } } }
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Every refusal is the person's to read; the human check starts over, as its pass was used.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                captchaToken = null
                ready {
                    it.copy(
                        error = errorMessage(e, Doing.SignUp),
                        humanCheckAttempt = it.humanCheckAttempt + 1,
                        checkPassed = false,
                    )
                }
            } finally {
                ready { it.copy(step = null) }
            }
        }
    }

    private fun ready(change: (SignUpUiState.Ready) -> SignUpUiState.Ready) =
        state.update { current -> if (current is SignUpUiState.Ready) change(current) else current }

    /** The server's human check page (web/src/routes/human-check); the screen adds the theme showing ([humanCheckPage]). */
    private fun humanCheckUrl(siteKey: String) = "${config.server.http}$HUMAN_CHECK_PATH?$SITE_KEY=$siteKey"

    private companion object {
        const val HUMAN_CHECK_PATH = "/human-check"
        const val SITE_KEY = "sitekey"
    }
}
