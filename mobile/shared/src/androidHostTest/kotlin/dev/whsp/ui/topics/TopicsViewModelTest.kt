package dev.whsp.ui.topics

import androidx.lifecycle.SavedStateHandle
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultKeptChanging
import dev.whsp.data.FakeTopics
import dev.whsp.data.PausedTopics
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.common.MIN_BUSY_MS
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_topic_limit
import dev.whsp.ui.resources.error_topic_name_taken
import dev.whsp.ui.resources.error_topic_name_too_long
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.error_vault_conflict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TopicsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val topics = FakeTopics(listOf(FakeTopics.topic("t0", "backups"), FakeTopics.topic("tm", "digest", muted = true)))

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle(), startAdding: Boolean = false) =
        TopicsViewModel(topics, saved, SERVER, startAdding, minBusyMs = 0)

    @Test
    fun `the list shows the vault's topics at once and fetches it again quietly`() {
        val state = viewModel().uiState.value
        assertEquals(listOf("backups" to false, "digest" to true), state.topics.map { it.name to it.muted })
        assertEquals(1, topics.refreshes)
    }

    @Test
    fun `coming back to the front asks again which topics are paused`() {
        val model = viewModel()
        model.onShown()
        assertEquals(0, topics.pausedRefreshes)
        model.onShown()
        assertEquals(1, topics.pausedRefreshes)
        assertEquals(1, topics.refreshes)
    }

    @Test
    fun `a topic no longer paused shows as taking messages again`() {
        val model = viewModel()
        topics.paused.value = PausedTopics(setOf("tm"), cap = 1)
        topics.paused.value = PausedTopics()
        assertEquals(listOf(false, false), model.uiState.value.topics.map { it.paused })
    }

    @Test
    fun `topics the server paused show as paused in the list`() {
        val model = viewModel()
        assertEquals(listOf(false, false), model.uiState.value.topics.map { it.paused })
        topics.paused.value = PausedTopics(setOf("tm"), cap = 1)
        assertEquals(listOf("backups" to false, "digest" to true), model.uiState.value.topics.map { it.name to it.paused })
    }

    @Test
    fun `a topic added closes the sheet and joins the list`() {
        val model = viewModel()
        model.onAdd()
        assertTrue(model.uiState.value.adding)
        model.onSubmit("  nas ")
        val state = model.uiState.value
        assertFalse(state.adding)
        assertEquals(listOf("backups", "digest", "nas"), state.topics.map { it.name })
    }

    @Test
    fun `add topic reads added for a moment once a topic is added`() {
        val model = viewModel()
        model.onAdd()
        assertFalse(model.uiState.value.justAdded)
        model.onSubmit("nas")
        assertTrue(model.uiState.value.justAdded)
        main.dispatcher.scheduler.advanceUntilIdle()
        assertFalse(model.uiState.value.justAdded)
    }

    @Test
    fun `a topic added is offered for opening once`() {
        val model = viewModel()
        model.onAdd()
        assertNull(model.uiState.value.added)
        model.onSubmit("nas")
        val added = model.uiState.value.added
        assertEquals("nas", model.uiState.value.topics.single { it.id == added }.name)
        model.onAddedOpened()
        assertNull(model.uiState.value.added)
    }

    @Test
    fun `a topic refused never reads added`() {
        val model = viewModel()
        model.onAdd()
        model.onSubmit("Backups")
        assertFalse(model.uiState.value.justAdded)
    }

    @Test
    fun `the sheet stays busy while the topic is saved and can't be closed`() {
        val hold = CompletableDeferred<Unit>().also { topics.hold = it }
        val model = viewModel()
        model.onAdd()
        model.onSubmit("nas")
        assertTrue(model.uiState.value.busy)
        model.onDismissAdd()
        assertTrue(model.uiState.value.adding)
        hold.complete(Unit)
        assertFalse(model.uiState.value.busy)
        assertFalse(model.uiState.value.adding)
    }

    @Test
    fun `a topic saved at once still reads busy for the minimum`() {
        val model = TopicsViewModel(topics, SavedStateHandle(), SERVER)
        model.onAdd()
        model.onSubmit("nas")
        main.dispatcher.scheduler.advanceTimeBy(MIN_BUSY_MS / 2)
        assertTrue(model.uiState.value.busy)
        assertTrue(model.uiState.value.adding)
        main.dispatcher.scheduler.advanceUntilIdle()
        assertFalse(model.uiState.value.busy)
        assertFalse(model.uiState.value.adding)
    }

    @Test
    fun `a name taken or too long is said under the field and editing clears it`() {
        val model = viewModel()
        model.onAdd()
        model.onSubmit("Backups")
        assertEquals(UiMessage(Res.string.error_topic_name_taken), model.uiState.value.nameError)
        assertTrue(model.uiState.value.adding)
        model.onNameEdited()
        assertNull(model.uiState.value.nameError)
        model.onSubmit("x".repeat(65))
        assertEquals(UiMessage(Res.string.error_topic_name_too_long, listOf("64")), model.uiState.value.nameError)
    }

    @Test
    fun `the account's topic cap is said under the field`() {
        topics.fails = ServerRefusal(403, ErrorCode.TOPIC_LIMIT, "x", limit = 5)
        val model = viewModel()
        model.onAdd()
        model.onSubmit("nas")
        assertEquals(UiMessage(Res.string.error_topic_limit, listOf("5")), model.uiState.value.nameError)
        assertNull(model.uiState.value.sheetError)
    }

    @Test
    fun `no connection or a vault that kept changing is said in the sheet and the sheet stays`() {
        val model = viewModel()
        model.onAdd()
        topics.fails = Unreachable("whsp.test", "connection refused")
        model.onSubmit("nas")
        assertEquals(UiMessage(Res.string.error_unreachable), model.uiState.value.sheetError)
        topics.fails = VaultKeptChanging(5)
        model.onSubmit("nas")
        assertEquals(UiMessage(Res.string.error_vault_conflict), model.uiState.value.sheetError)
        assertTrue(model.uiState.value.adding)
        assertEquals(2, model.uiState.value.topics.size)
    }

    @Test
    fun `the sheet open survives a restart and the inbox's add opens it only once`() {
        val saved = SavedStateHandle()
        viewModel(saved, startAdding = true).onDismissAdd()
        assertFalse(viewModel(saved, startAdding = true).uiState.value.adding)

        val again = SavedStateHandle()
        viewModel(again).onAdd()
        assertTrue(viewModel(again).uiState.value.adding)
        assertTrue(viewModel(SavedStateHandle(), startAdding = true).uiState.value.adding)
    }

    @Test
    fun `a webhook topic is made when webhook is picked and the next sheet opens on sealed`() {
        val model = viewModel()
        model.onAdd()
        assertFalse(model.uiState.value.webhook)
        assertEquals(SERVER, model.uiState.value.server)
        model.onWay(true)
        assertTrue(model.uiState.value.webhook)
        model.onSubmit("front-door")
        val added = model.uiState.value.topics.single { it.name == "front-door" }
        assertTrue(added.webhook)
        model.onAdd()
        assertFalse(model.uiState.value.webhook)
    }

    @Test
    fun `the way picked survives the process being stopped`() {
        val saved = SavedStateHandle()
        viewModel(saved).apply {
            onAdd()
            onWay(true)
        }
        assertTrue(viewModel(saved).uiState.value.webhook)
    }

    private companion object {
        const val SERVER = "whsp.test"
    }
}
