package dev.whsp.ui.settings

import dev.whsp.client.ServerUrl
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.FakeSession
import dev.whsp.data.MemoryPreferences
import dev.whsp.data.SessionState
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.changes.WhatsNew
import dev.whsp.ui.theme.ThemeChoice
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val session = FakeSession(FakeSession.unlocked("alice@example.com"))
    private val preferences = MemoryPreferences()
    private val config = AppConfig(ServerUrl.parse("https://whsp.example.com"), "0.1.0", "abc123")

    private fun viewModel() = SettingsViewModel(session, AppSettings(preferences), config, WhatsNew(preferences, emptyList()))

    @Test
    fun `settings show the account the server and the version`() {
        val state = viewModel().uiState.value
        assertEquals("alice@example.com", state.email)
        assertEquals("whsp.example.com", state.server)
        assertEquals("0.1.0", state.version)
        assertEquals(ThemeChoice.System, state.theme)
    }

    @Test
    fun `a theme picked shows at once and is kept on the phone`() {
        val model = viewModel()
        model.onTheme(ThemeChoice.Dark)
        assertEquals(ThemeChoice.Dark, model.uiState.value.theme)
        assertEquals(ThemeChoice.Dark, preferences.theme)
        assertEquals(ThemeChoice.Dark, AppSettings(preferences).theme.value)
    }

    @Test
    fun `lock locks the session`() {
        viewModel().onLock()
        assertEquals(1, session.locks)
        assertEquals(SessionState.Locked("alice@example.com"), session.state.value)
    }

    @Test
    fun `sign out signs the session out`() {
        viewModel().onSignOut()
        assertEquals(1, session.signOuts)
    }
}
