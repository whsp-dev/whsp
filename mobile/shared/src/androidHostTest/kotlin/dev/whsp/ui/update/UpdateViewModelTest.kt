package dev.whsp.ui.update

import dev.whsp.client.ServerUrl
import dev.whsp.core.MinVersions
import dev.whsp.core.ServerPublicConfig
import dev.whsp.data.AppConfig
import dev.whsp.data.AppUpdate
import dev.whsp.data.FakeSession
import dev.whsp.data.UpdateNeed
import dev.whsp.data.UpdateSource
import dev.whsp.data.Updater
import dev.whsp.ui.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeUpdater(override val source: UpdateSource) : Updater {
    var opened = 0

    override fun open() {
        opened++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `the screen says what the server needs and its button opens where this app updates from`() = runTest {
        val session = FakeSession(FakeSession.unlocked("alice@example.com"))
        session.config = { ServerPublicConfig(minVersions = MinVersions(android = "1.3.0")) }
        val update = AppUpdate(session, "1.2.1", backgroundScope, platform = "android")
        val updater = FakeUpdater(UpdateSource.GooglePlay)
        val model = UpdateViewModel(update, updater, AppConfig(ServerUrl.parse("https://whsp.dev"), "1.2.1", "abc123"))
        update.check()
        runCurrent()
        assertEquals(UpdateUiState(UpdateNeed.Server("1.3.0"), "whsp.dev", "1.2.1", UpdateSource.GooglePlay), model.uiState.value)
        model.onUpdate()
        assertEquals(1, updater.opened)
    }
}
