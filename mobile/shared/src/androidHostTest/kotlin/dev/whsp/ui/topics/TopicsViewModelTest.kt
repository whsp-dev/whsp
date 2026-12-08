package dev.whsp.ui.topics

import androidx.lifecycle.SavedStateHandle
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultKeptChanging
import dev.whsp.data.FakeTopics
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
        assertTrue(state.editable)
        assertEquals(1, topics.refreshes)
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
    fun `a vault a newer whsp saved is listed but read only`() {
        val newer = FakeTopics(listOf(FakeTopics.topic("t0", "backups")), version = 99)
        val state = TopicsViewModel(newer, SavedStateHandle(), SERVER).uiState.value
        assertFalse(state.editable)
        assertEquals(listOf("backups"), state.topics.map { it.name })
    }

    @Test
    fun `only sealed is offered until the server says it makes webhook topics`() {
        val model = viewModel()
        model.onAdd()
        model.onWay(true)
        assertFalse(model.uiState.value.webhooks)
        assertFalse(model.uiState.value.webhook)
        model.onSubmit("nas")
        assertEquals(listOf(false, false, false), topics.vault.value?.topics?.map { it.isWebhook })
    }

    @Test
    fun `the sheet asks the server again as it opens so webhook appears once it's reachable`() {
        val model = viewModel()
        assertFalse(model.uiState.value.webhooks)
        topics.webhooks = true
        model.onAdd()
        assertTrue(model.uiState.value.webhooks)
    }

    @Test
    fun `a webhook topic is made when webhook is picked and the next sheet opens on sealed`() {
        topics.webhooks = true
        val model = viewModel()
        model.onAdd()
        assertEquals(true to false, model.uiState.value.webhooks to model.uiState.value.webhook)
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
        topics.webhooks = true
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
