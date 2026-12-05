package dev.whsp.ui.home

import dev.whsp.data.FakeSession
import dev.whsp.data.SessionState
import dev.whsp.ui.MainDispatcherRule
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val session = FakeSession(FakeSession.unlocked("alice@example.com"))

    @Test
    fun `home says who is signed in`() {
        assertEquals("alice@example.com", HomeViewModel(session).uiState.value.email)
    }

    @Test
    fun `lock locks the session`() {
        HomeViewModel(session).onLock()
        assertEquals(1, session.locks)
        assertEquals(SessionState.Locked("alice@example.com"), session.state.value)
    }

    @Test
    fun `sign out signs the session out`() {
        HomeViewModel(session).onSignOut()
        assertEquals(1, session.signOuts)
    }
}
