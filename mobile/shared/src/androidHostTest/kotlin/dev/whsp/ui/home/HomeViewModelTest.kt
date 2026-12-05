package dev.whsp.ui.home

import dev.whsp.data.FakeSession
import dev.whsp.ui.MainDispatcherRule
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `home says who is signed in`() {
        val session = FakeSession(FakeSession.unlocked("alice@example.com"))
        assertEquals("alice@example.com", HomeViewModel(session).uiState.value.email)
    }
}
