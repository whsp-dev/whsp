package dev.whsp.ui.inbox

import dev.whsp.core.NotificationPayload
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.WhspCrypto
import dev.whsp.data.FakeSession
import dev.whsp.data.InboxEvent
import dev.whsp.data.Notifier
import dev.whsp.data.OpenedMessage
import dev.whsp.data.PushWake
import dev.whsp.data.SessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What was posted, as (topic name, body), and what was taken down. */
private class FakeNotifier : Notifier {
    val shown = mutableListOf<Pair<String, String>>()
    val cancelled = mutableListOf<String>()

    override suspend fun show(message: OpenedMessage, topicName: String) {
        shown += topicName to message.payload.body
    }

    override fun cancel(ids: Collection<String>) {
        cancelled += ids
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PushWakeTest {
    private val inbox = FakeInbox()
    private val notifier = FakeNotifier()
    private lateinit var backups: TopicKeyPair
    private lateinit var ci: TopicKeyPair

    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        backups = WhspCrypto.generateTopicKeyPair()
        ci = WhspCrypto.generateTopicKeyPair()
        body()
    }

    private fun TestScope.wake(session: FakeSession): PushWake = PushWake(session, inbox, notifier, backgroundScope).also { runCurrent() }

    private fun unlocked(muted: Set<String> = emptySet()) = FakeSession(FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci"), muted))

    @Test
    fun `a wake-up notifies each new message opened here`() = test {
        inbox.add(backups, NotificationPayload(body = "old"))
        inbox.publish(backups, NotificationPayload(body = "backup finished"))
        inbox.publish(ci, NotificationPayload(title = "Deploy", body = "deploy failed", priority = 5))
        wake(unlocked()).wake()
        assertEquals(listOf("backups" to "backup finished", "ci" to "deploy failed"), notifier.shown.sortedBy { it.first })
    }

    @Test
    fun `a muted topic and a showing app post nothing`() = test {
        inbox.publish(ci, NotificationPayload(body = "muted"))
        wake(unlocked(muted = setOf(ci.topicId))).wake()
        inbox.foreground = true
        inbox.publish(backups, NotificationPayload(body = "seen in the inbox"))
        wake(unlocked()).wake()
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `a locked app opens nothing`() = test {
        inbox.publish(backups, NotificationPayload(body = "sealed"))
        wake(FakeSession(SessionState.Locked("alice@example.com"))).wake()
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `a topic made elsewhere fetches the vault before it opens`() = test {
        val session = FakeSession(FakeInbox.unlocked(listOf(backups), listOf("backups")))
        session.vaultOnRefresh = FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci"))
        inbox.publish(ci, NotificationPayload(body = "new topic"))
        wake(session).wake()
        assertEquals(1, session.vaultRefreshes)
        assertEquals(listOf("ci" to "new topic"), notifier.shown)
    }

    @Test
    fun `reading or deleting a message takes its notification down`() = test {
        wake(unlocked())
        inbox.events.emit(InboxEvent.Read(setOf("m1")))
        inbox.events.emit(InboxEvent.Removed(setOf("m2"), emptyMap()))
        runCurrent()
        assertEquals(listOf("m1", "m2"), notifier.cancelled)
    }
}
