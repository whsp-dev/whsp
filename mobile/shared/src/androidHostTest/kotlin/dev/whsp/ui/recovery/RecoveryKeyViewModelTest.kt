package dev.whsp.ui.recovery

import dev.whsp.data.FakeSession
import dev.whsp.data.SessionState
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.recovery_confirm_wrong
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecoveryKeyViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val session = FakeSession(FakeSession.unlocked("alice@example.com", recoveryKey = FakeSession.RECOVERY_KEY))

    @Test
    fun `the key and its account come from the session`() {
        val state = RecoveryKeyViewModel(session).uiState.value
        assertEquals(FakeSession.RECOVERY_KEY, state.recoveryKey)
        assertEquals("alice@example.com", state.email)
    }

    @Test
    fun `typing the wrong ending keeps the key and says how it ends`() {
        val viewModel = RecoveryKeyViewModel(session)
        viewModel.onConfirm("abcdef")
        assertEquals(Res.string.recovery_confirm_wrong, viewModel.uiState.value.error?.resource)
        assertEquals(FakeSession.RECOVERY_KEY, assertIs<SessionState.Unlocked>(session.state.value).recoveryKey)
    }

    @Test
    fun `typing its last characters drops the key and goes on`() {
        RecoveryKeyViewModel(session).onConfirm(" 123456 ")
        assertNull(assertIs<SessionState.Unlocked>(session.state.value).recoveryKey)
    }

    @Test
    fun `the ending is the last six characters spaces around it ignored`() {
        assertTrue(confirmsRecoveryKey("whsp_rec_abcdefghij", " efghij "))
        assertFalse(confirmsRecoveryKey("whsp_rec_abcdefghij", "fghij"))
        assertFalse(confirmsRecoveryKey("whsp_rec_abcdefghij", "EFGHIJ"))
    }
}
