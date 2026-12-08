package dev.whsp.ui.signin

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.data.FakeSession
import dev.whsp.data.SessionState
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_invalid_credentials
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.sign_in_email_required
import dev.whsp.ui.resources.sign_in_password_required
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SignInViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val session = FakeSession()

    @Test
    fun `an empty email or password is asked for under its own field before anything is sent`() {
        val viewModel = SignInViewModel(session, minBusyMs = 0)
        viewModel.onSubmit(" ", "secret")
        assertEquals(Res.string.sign_in_email_required, viewModel.uiState.value.emailError?.resource)
        assertNull(viewModel.uiState.value.passwordError)
        assertNull(viewModel.uiState.value.error)
        viewModel.onSubmit("alice@example.com", "")
        assertNull(viewModel.uiState.value.emailError)
        assertEquals(Res.string.sign_in_password_required, viewModel.uiState.value.passwordError?.resource)
        viewModel.onSubmit("", "")
        assertEquals(Res.string.sign_in_email_required, viewModel.uiState.value.emailError?.resource)
        assertEquals(Res.string.sign_in_password_required, viewModel.uiState.value.passwordError?.resource)
        assertTrue(session.signIns.isEmpty())
    }

    @Test
    fun `signing in sends the trimmed email and the password as typed`() {
        SignInViewModel(session, minBusyMs = 0).onSubmit("  alice@example.com ", " pass word ")
        assertEquals(listOf("alice@example.com" to " pass word "), session.signIns)
    }

    @Test
    fun `a refused password says so and the step clears`() {
        session.signInFails = ServerRefusal(401, ErrorCode.INVALID_CREDENTIALS, "no")
        val viewModel = SignInViewModel(session, minBusyMs = 0)
        viewModel.onSubmit("alice@example.com", "wrong")
        assertEquals(Res.string.error_invalid_credentials, viewModel.uiState.value.error?.resource)
        assertNull(viewModel.uiState.value.step)
    }

    @Test
    fun `no connection says the server cannot be reached`() {
        session.signInFails = Unreachable("http://whsp.test", "refused")
        val viewModel = SignInViewModel(session, minBusyMs = 0)
        viewModel.onSubmit("alice@example.com", "secret")
        assertEquals(Res.string.error_unreachable, viewModel.uiState.value.error?.resource)
    }

    @Test
    fun `a locked account unlocks with its remembered email`() {
        session.state.value = SessionState.Locked("alice@example.com", expired = true)
        val viewModel = SignInViewModel(session, minBusyMs = 0)
        assertEquals("alice@example.com", viewModel.uiState.value.lockedEmail)
        assertTrue(viewModel.uiState.value.expired)
        viewModel.onSubmit("", "secret")
        assertEquals(listOf("alice@example.com" to "secret"), session.signIns)
    }

    @Test
    fun `switching account forgets the remembered email`() {
        session.state.value = SessionState.Locked("alice@example.com")
        val viewModel = SignInViewModel(session, minBusyMs = 0)
        viewModel.onSwitchAccount()
        assertEquals(1, session.forgotEmail)
        assertNull(viewModel.uiState.value.lockedEmail)
    }

    @Test
    fun `a deleted account is said on the sign-in screen`() {
        session.state.value = SessionState.SignedOut(deleted = true)
        assertTrue(SignInViewModel(session, minBusyMs = 0).uiState.value.deleted)
    }
}
