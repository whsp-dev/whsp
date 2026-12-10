package dev.whsp.ui.topic

import androidx.lifecycle.SavedStateHandle
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.core.AccountStatus
import dev.whsp.core.WhspProtocol
import dev.whsp.data.FakePlan
import dev.whsp.data.FakeTopics
import dev.whsp.data.PausedTopics
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_topic_disabled
import dev.whsp.ui.resources.error_topic_name_taken
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.error_webhook_url_stopped
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopicViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val topics = FakeTopics(listOf(FakeTopics.topic("t1", "backups"), FakeTopics.topic("t2", "ci")))
    private val hooks = FakeTopics(listOf(FakeTopics.hook("t3", "front-door")))
    private val plan = FakePlan()

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) = TopicViewModel("t1", topics, plan, saved, minBusyMs = 0)

    @Test
    fun `the topic shows its name and publish key and never its secret key`() {
        val state = viewModel().uiState.value
        assertEquals("backups", state.name)
        assertEquals("BPubt1", state.publicKey)
        assertFalse(state.toString().contains("sect1"))
        assertFalse(state.gone)
    }

    @Test
    fun `the paused topics are asked again each time the topic comes to the front`() {
        val model = viewModel()
        assertEquals(0, topics.pausedRefreshes)
        model.onShown()
        model.onShown()
        assertEquals(2, topics.pausedRefreshes)
        assertEquals(0, topics.refreshes)
    }

    @Test
    fun `a paused topic says why with the plan's cap and another topic doesn't`() {
        val model = viewModel()
        assertNull(model.uiState.value.paused)
        topics.paused.value = PausedTopics(setOf("t1"), cap = 1)
        assertEquals(UiMessage(Res.string.error_topic_disabled, listOf("1")), model.uiState.value.paused)
        topics.paused.value = PausedTopics(setOf("t2"), cap = 1)
        assertNull(model.uiState.value.paused)
    }

    @Test
    fun `mute and unmute save the vault and the switch moves at once`() {
        val hold = CompletableDeferred<Unit>().also { topics.hold = it }
        val model = viewModel()
        model.onMute(true)
        assertTrue(model.uiState.value.muted)
        hold.complete(Unit)
        assertTrue(checkNotNull(topics.vault.value).topics.first().muted)
        topics.hold = null
        model.onMute(false)
        assertFalse(model.uiState.value.muted)
        assertFalse(checkNotNull(topics.vault.value).topics.first().muted)
    }

    @Test
    fun `a mute that fails springs back and says why`() {
        topics.fails = Unreachable("whsp.test", "connection refused")
        val model = viewModel()
        model.onMute(true)
        assertFalse(model.uiState.value.muted)
        assertEquals(UiMessage(Res.string.error_unreachable), model.uiState.value.error)
    }

    @Test
    fun `rename saves the new name and closes the sheet`() {
        val model = viewModel()
        model.onRename()
        assertTrue(model.uiState.value.renaming)
        model.onSubmitRename(" nightly ")
        assertFalse(model.uiState.value.renaming)
        assertEquals("nightly", model.uiState.value.name)
    }

    @Test
    fun `a name another topic has is said under the field and the sheet stays`() {
        val model = viewModel()
        model.onRename()
        model.onSubmitRename("CI")
        assertEquals(UiMessage(Res.string.error_topic_name_taken), model.uiState.value.nameError)
        assertTrue(model.uiState.value.renaming)
        model.onNameEdited()
        assertNull(model.uiState.value.nameError)
    }

    @Test
    fun `delete asks first then deletes and closes`() {
        val model = viewModel()
        model.onDelete()
        assertTrue(model.uiState.value.confirmingDelete)
        model.onKeep()
        assertFalse(model.uiState.value.confirmingDelete)
        assertEquals(2, checkNotNull(topics.vault.value).topics.size)

        model.onDelete()
        model.onConfirmDelete()
        val state = model.uiState.value
        assertTrue(state.deleted)
        assertFalse(state.gone)
        assertFalse(state.confirmingDelete)
        assertEquals(listOf("t2"), checkNotNull(topics.vault.value).topics.map { it.topicId })
    }

    @Test
    fun `a topic being deleted shows as it was until the delete is done`() {
        val hold = CompletableDeferred<Unit>().also { topics.hold = it }
        val model = viewModel()
        model.onDelete()
        model.onConfirmDelete()
        // Out of the vault, the server not yet told: as the real delete does it.
        topics.vault.value = checkNotNull(topics.vault.value).copy(topics = checkNotNull(topics.vault.value).topics.drop(1))
        val deleting = model.uiState.value
        assertEquals("backups", deleting.name)
        assertTrue(deleting.confirmingDelete)
        assertEquals(TopicWork.Delete, deleting.working)
        assertFalse(deleting.gone)
        assertFalse(deleting.deleted)
        hold.complete(Unit)
        val done = model.uiState.value
        assertTrue(done.deleted)
        assertEquals("backups", done.name)
        assertFalse(done.gone)
    }

    @Test
    fun `a delete that fails keeps the topic and says why in the confirm`() {
        topics.fails = Unreachable("whsp.test", "connection refused")
        val model = viewModel()
        model.onDelete()
        model.onConfirmDelete()
        assertFalse(model.uiState.value.deleted)
        assertTrue(model.uiState.value.confirmingDelete)
        assertEquals(UiMessage(Res.string.error_unreachable), model.uiState.value.error)
        model.onKeep()
        assertFalse(model.uiState.value.confirmingDelete)
        assertNull(model.uiState.value.error)
    }

    @Test
    fun `a topic deleted on another device says so`() {
        val model = viewModel()
        topics.vault.value = checkNotNull(topics.vault.value).copy(topics = emptyList())
        assertTrue(model.uiState.value.gone)
    }

    @Test
    fun `an open sheet or confirm survives a restart`() {
        val saved = SavedStateHandle()
        viewModel(saved).onRename()
        assertTrue(viewModel(saved).uiState.value.renaming)
        val again = SavedStateHandle()
        viewModel(again).onDelete()
        assertTrue(viewModel(again).uiState.value.confirmingDelete)
    }

    @Test
    fun `a test goes at the picked priority and the button says sent`() {
        val model = viewModel()
        model.onSend()
        model.onPriority(5)
        model.onSubmitSend("  ", "Hello from backups\n")
        assertEquals(listOf<List<Any?>>(listOf("t1", null, "Hello from backups", 5, WhspProtocol.DEFAULT_TTL_SECONDS)), topics.sent)
        val state = model.uiState.value
        assertTrue(state.sent)
        assertTrue(state.justSent)
        assertTrue(state.sending)
    }

    @Test
    fun `a test goes kept as long as picked from what the plan keeps`() {
        plan.status = status(maxTtlSeconds = WhspProtocol.MAX_TTL_SECONDS)
        val model = viewModel()
        model.onShown()
        assertEquals(listOf(3_600, 43_200, 86_400, 259_200, 604_800), model.uiState.value.lifetimes)
        model.onSend()
        model.onTtl(604_800)
        model.onSubmitSend("", "Hello")
        assertEquals(604_800, topics.sent.single()[4])
    }

    @Test
    fun `a plan that keeps less offers only that and picks its longest`() {
        plan.status = status(maxTtlSeconds = 86_400)
        val model = viewModel()
        model.onShown()
        assertEquals(listOf(3_600, 43_200, 86_400) to 86_400, model.uiState.value.let { it.lifetimes to it.ttl })
    }

    @Test
    fun `a longest that isn't one of the lifetimes is offered too`() {
        plan.status = status(maxTtlSeconds = 14 * 86_400)
        val model = viewModel()
        model.onShown()
        assertEquals(1_209_600, model.uiState.value.lifetimes.last())
    }

    @Test
    fun `a plan that can't be read offers lifetimes up to the default`() {
        plan.fails = Unreachable("whsp.test", "connection refused")
        val model = viewModel()
        model.onShown()
        assertEquals(WhspProtocol.DEFAULT_TTL_SECONDS, model.uiState.value.lifetimes.last())
    }

    @Test
    fun `a blank message isn't sent`() {
        val model = viewModel()
        model.onSend()
        model.onSubmitSend("Title", " ")
        assertTrue(topics.sent.isEmpty())
    }

    @Test
    fun `a test that fails says why in the sheet and the sheet stays`() {
        topics.fails = Unreachable("whsp.test", "connection refused")
        val model = viewModel()
        model.onSend()
        model.onSubmitSend("", "Hello")
        val state = model.uiState.value
        assertEquals(UiMessage(Res.string.error_unreachable), state.sendError)
        assertFalse(state.sent)
        assertTrue(state.sending)
    }

    @Test
    fun `the send sheet its priority and its lifetime come back after the process is stopped`() {
        val saved = SavedStateHandle()
        viewModel(saved).apply {
            onSend()
            onPriority(1)
            onTtl(3_600)
        }
        val state = viewModel(saved).uiState.value
        assertTrue(state.sending)
        assertEquals(1 to 3_600, state.priority to state.ttl)
    }

    @Test
    fun `a webhook topic shows its url concealed after the token's start`() {
        val sealed = viewModel().uiState.value
        assertFalse(sealed.webhook)
        assertNull(sealed.webhookUrl)
        val state = TopicViewModel("t3", hooks, plan, SavedStateHandle(), minBusyMs = 0).uiState.value
        assertTrue(state.webhook)
        assertEquals(FakeTopics.HOOKS + "whsp_hook_t3", state.webhookUrl)
        assertEquals(FakeTopics.HOOKS + "whsp_hook_", checkNotNull(state.webhookUrl).take(state.webhookUrlShown))
    }

    @Test
    fun `new url asks first and keeping the url changes nothing`() {
        val model = TopicViewModel("t3", hooks, plan, SavedStateHandle(), minBusyMs = 0)
        model.onNewUrl()
        assertTrue(model.uiState.value.confirmingNewUrl)
        assertNull(model.uiState.value.working)
        model.onKeepUrl()
        assertFalse(model.uiState.value.confirmingNewUrl)
        assertEquals(FakeTopics.HOOKS + "whsp_hook_t3", model.uiState.value.webhookUrl)
    }

    @Test
    fun `new url replaces the url once confirmed and says the old one stopped`() {
        val hold = CompletableDeferred<Unit>().also { hooks.hold = it }
        val model = TopicViewModel("t3", hooks, plan, SavedStateHandle(), minBusyMs = 0)
        model.onNewUrl()
        model.onConfirmNewUrl()
        assertEquals(TopicWork.NewUrl, model.uiState.value.working)
        model.onKeepUrl()
        assertTrue(model.uiState.value.confirmingNewUrl)
        hold.complete(Unit)
        assertNull(model.uiState.value.working)
        assertFalse(model.uiState.value.confirmingNewUrl)
        assertTrue(model.uiState.value.newUrl)
        assertEquals(FakeTopics.HOOKS + "whsp_hook_new1", model.uiState.value.webhookUrl)
    }

    @Test
    fun `a new url that fails keeps the old one and says why`() {
        hooks.fails = Unreachable("whsp.test", "connection refused")
        val model = TopicViewModel("t3", hooks, plan, SavedStateHandle(), minBusyMs = 0)
        model.onNewUrl()
        model.onConfirmNewUrl()
        assertFalse(model.uiState.value.newUrl)
        assertEquals(FakeTopics.HOOKS + "whsp_hook_t3", model.uiState.value.webhookUrl)
        assertEquals(UiMessage(Res.string.error_unreachable), model.uiState.value.error)
    }

    @Test
    fun `a webhook topic whose vault lost its token has no url`() {
        val lost = FakeTopics(listOf(FakeTopics.hook("t9", "door", token = null)))
        val state = TopicViewModel("t9", lost, plan, SavedStateHandle(), minBusyMs = 0).uiState.value
        assertTrue(state.webhook)
        assertNull(state.webhookUrl)
    }

    @Test
    fun `new url makes one at once when there's no url to lose`() {
        val lost = FakeTopics(listOf(FakeTopics.hook("t9", "door", token = null)))
        val model = TopicViewModel("t9", lost, plan, SavedStateHandle(), minBusyMs = 0)
        model.onNewUrl()
        assertFalse(model.uiState.value.confirmingNewUrl)
        assertTrue(model.uiState.value.newUrl)
        assertEquals(FakeTopics.HOOKS + "whsp_hook_new1", model.uiState.value.webhookUrl)
    }

    @Test
    fun `the new url confirm survives a restart`() {
        val saved = SavedStateHandle()
        TopicViewModel("t3", hooks, plan, saved, minBusyMs = 0).onNewUrl()
        assertTrue(TopicViewModel("t3", hooks, plan, saved, minBusyMs = 0).uiState.value.confirmingNewUrl)
    }

    @Test
    fun `a test to a webhook url the server no longer knows says the url stopped`() {
        hooks.fails = ServerRefusal(404, ErrorCode.UNKNOWN_TOPIC, ErrorCode.UNKNOWN_TOPIC)
        val model = TopicViewModel("t3", hooks, plan, SavedStateHandle(), minBusyMs = 0)
        model.onSend()
        model.onSubmitSend("", "Opened")
        assertEquals(UiMessage(Res.string.error_webhook_url_stopped), model.uiState.value.sendError)
    }
}

private fun status(maxTtlSeconds: Int) = AccountStatus(
    accountId = "a1",
    email = "alice@example.com",
    createdAtMs = 0,
    maxTopicCount = 5,
    maxTtlSeconds = maxTtlSeconds,
    topicCount = 1,
    todayMessageCount = 0,
)
