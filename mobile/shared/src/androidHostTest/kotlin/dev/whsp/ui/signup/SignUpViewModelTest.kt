package dev.whsp.ui.signup

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.ServerUrl
import dev.whsp.client.Unreachable
import dev.whsp.core.ServerPublicConfig
import dev.whsp.data.AppConfig
import dev.whsp.data.FakeSession
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.components.platform.HumanCheckEvent
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.sign_up_password_short
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SignUpViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val session = FakeSession()
    private val config = AppConfig(ServerUrl.parse("https://whsp.example.com"), version = "1.0", buildId = "test")

    private fun withCheck() = apply { session.config = { ServerPublicConfig(1, allowSignup = true, turnstileSiteKey = "site-key") } }

    private fun SignUpViewModel.ready() = assertIs<SignUpUiState.Ready>(uiState.value)

    @Test
    fun `a server without a human check opens the form ready to send`() {
        val form = SignUpViewModel(session, config, minBusyMs = 0).ready()
        assertEquals(null, form.humanCheckUrl)
        assertFalse(form.awaitingCheck)
    }

    @Test
    fun `a server with a human check loads its page in the light theme and waits for it`() {
        withCheck()
        val form = SignUpViewModel(session, config, minBusyMs = 0).ready()
        assertEquals("https://whsp.example.com/human-check?sitekey=site-key", form.humanCheckUrl)
        assertTrue(form.awaitingCheck)
    }

    @Test
    fun `a server that takes no sign-ups says so`() {
        session.config = { ServerPublicConfig(1, allowSignup = false, turnstileSiteKey = null) }
        assertEquals(SignUpUiState.Closed, SignUpViewModel(session, config, minBusyMs = 0).uiState.value)
    }

    @Test
    fun `no connection offers to ask again`() {
        session.config = { throw Unreachable("https://whsp.example.com", "refused") }
        val viewModel = SignUpViewModel(session, config, minBusyMs = 0)
        assertEquals(Res.string.error_unreachable, assertIs<SignUpUiState.Error>(viewModel.uiState.value).message.resource)
        session.config = { ServerPublicConfig(1, allowSignup = true, turnstileSiteKey = null) }
        viewModel.load()
        viewModel.ready()
    }

    @Test
    fun `a short password is refused under its field before anything is sent`() {
        val viewModel = SignUpViewModel(session, config, minBusyMs = 0)
        viewModel.onSubmit("alice@example.com", "short")
        assertEquals(Res.string.sign_up_password_short, viewModel.ready().passwordError?.resource)
        assertEquals(null, viewModel.ready().emailError)
        assertEquals(null, viewModel.ready().error)
        assertTrue(session.signUps.isEmpty())
    }

    @Test
    fun `nothing is sent until the human check passes and then its token goes with it`() {
        withCheck()
        val viewModel = SignUpViewModel(session, config, minBusyMs = 0)
        viewModel.onSubmit("alice@example.com", "correct horse battery staple")
        assertTrue(session.signUps.isEmpty())
        viewModel.onHumanCheck(HumanCheckEvent.Passed("pass-token"))
        viewModel.onSubmit("alice@example.com", "correct horse battery staple")
        assertEquals(listOf(Triple<String, String, String?>("alice@example.com", "correct horse battery staple", "pass-token")), session.signUps)
    }

    @Test
    fun `an expired check must pass again`() {
        withCheck()
        val viewModel = SignUpViewModel(session, config, minBusyMs = 0)
        viewModel.onHumanCheck(HumanCheckEvent.Passed("pass-token"))
        viewModel.onHumanCheck(HumanCheckEvent.Expired)
        assertTrue(viewModel.ready().awaitingCheck)
    }

    @Test
    fun `a refused sign-up says why and asks for a fresh check`() {
        withCheck()
        session.signUpFails = ServerRefusal(409, ErrorCode.EMAIL_TAKEN, "taken")
        val viewModel = SignUpViewModel(session, config, minBusyMs = 0)
        viewModel.onHumanCheck(HumanCheckEvent.Passed("pass-token"))
        viewModel.onSubmit("alice@example.com", "correct horse battery staple")
        val form = viewModel.ready()
        assertTrue(form.error != null)
        assertEquals(1, form.humanCheckAttempt)
        assertTrue(form.awaitingCheck)
        assertEquals(null, form.step)
    }
}
