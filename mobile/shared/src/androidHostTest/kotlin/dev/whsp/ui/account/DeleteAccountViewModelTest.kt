package dev.whsp.ui.account

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.data.FakeSession
import dev.whsp.data.SessionState
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_invalid_password
import dev.whsp.ui.resources.sign_in_password_required
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeleteAccountViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val session = FakeSession(FakeSession.unlocked("alice@example.com"))

    @Test
    fun `deleting with the password deletes the account and signs out`() {
        DeleteAccountViewModel(session, minBusyMs = 0).onDelete("correct horse")
        assertEquals(listOf("correct horse"), session.deletes)
        assertEquals(SessionState.SignedOut(deleted = true), session.state.value)
    }

    @Test
    fun `an empty password asks for it and deletes nothing`() {
        val model = DeleteAccountViewModel(session, minBusyMs = 0)
        model.onDelete("")
        assertEquals(UiMessage(Res.string.sign_in_password_required), model.uiState.value.passwordError)
        assertTrue(session.deletes.isEmpty())
    }

    @Test
    fun `a wrong password says nothing was deleted under the field`() {
        session.deleteFails = ServerRefusal(401, ErrorCode.INVALID_CREDENTIALS, "wrong", null)
        val model = DeleteAccountViewModel(session, minBusyMs = 0)
        model.onDelete("wrong")
        assertEquals(UiMessage(Res.string.error_invalid_password), model.uiState.value.passwordError)
        assertEquals(null, model.uiState.value.error)
        assertFalse(model.uiState.value.busy)
        assertTrue(session.state.value is SessionState.Unlocked)
    }
}
