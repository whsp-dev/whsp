package dev.whsp.ui.message

import dev.whsp.core.NotificationPayload
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.WhspCrypto
import dev.whsp.data.FakeSession
import dev.whsp.data.InboxEvent
import dev.whsp.data.openMessage
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.inbox.FakeInbox
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MessageViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val inbox = FakeInbox()

    private fun TestScope.viewModel(id: String, topic: TopicKeyPair) =
        MessageViewModel(id, inbox, FakeSession(FakeInbox.unlocked(listOf(topic), listOf("ci"))), UnconfinedTestDispatcher(testScheduler), minBusyMs = 0)

    @Test
    fun `opening a message shows it whole and marks it read`() = runTest {
        val topic = WhspCrypto.generateTopicKeyPair()
        val message = inbox.add(topic, NotificationPayload(title = "Deploy failed", body = "main", tags = listOf("ci")))
        val model = viewModel(message.id, topic)
        runCurrent()
        val state = model.uiState.value
        assertEquals("Deploy failed", state.message?.payload?.title)
        assertEquals("ci", state.topicName)
        assertTrue(inbox.held.single().read)
    }

    @Test
    fun `a message handed over by the inbox shows before it is opened again`() = runTest {
        val topic = WhspCrypto.generateTopicKeyPair()
        val message = inbox.add(topic, NotificationPayload(title = "Deploy failed", body = "main"))
        val session = FakeInbox.unlocked(listOf(topic), listOf("ci"))
        val opened = assertNotNull(openMessage(inbox.held.single(), session.vault.topics.associateBy { it.topicId }))
        val handoff = MessageHandoff().apply { give(opened) }
        val model = MessageViewModel(
            message.id,
            inbox,
            FakeSession(session),
            StandardTestDispatcher(testScheduler),
            minBusyMs = 0,
            handoff = handoff,
        )
        assertEquals("Deploy failed", model.uiState.value.message?.payload?.title)
        assertEquals("ci", model.uiState.value.topicName)
        assertNull(handoff.take(message.id))
        runCurrent()
        assertTrue(inbox.held.single().read)
    }

    @Test
    fun `a message deleted elsewhere is gone`() = runTest {
        val topic = WhspCrypto.generateTopicKeyPair()
        val message = inbox.add(topic, NotificationPayload(body = "one"))
        val model = viewModel(message.id, topic)
        runCurrent()
        inbox.events.emit(InboxEvent.Removed(setOf(message.id), emptyMap()))
        runCurrent()
        assertTrue(model.uiState.value.gone)
    }

    @Test
    fun `deleting closes the screen and a refusal says why`() = runTest {
        val topic = WhspCrypto.generateTopicKeyPair()
        val message = inbox.add(topic, NotificationPayload(body = "one"))
        val model = viewModel(message.id, topic)
        runCurrent()
        inbox.deleteFails = true
        model.onDelete()
        runCurrent()
        assertNotNull(model.uiState.value.error)
        inbox.deleteFails = false
        model.onDelete()
        runCurrent()
        assertTrue(model.uiState.value.deleted)
        assertTrue(inbox.held.isEmpty())
    }
}
