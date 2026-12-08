package dev.whsp.ui.inbox

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.core.NotificationPayload
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.WhspCrypto
import dev.whsp.data.CacheFilter
import dev.whsp.data.FakeSession
import dev.whsp.data.InboxEvent
import dev.whsp.data.InboxShown
import dev.whsp.data.InboxVisibility
import dev.whsp.data.Notifier
import dev.whsp.data.OpenedMessage
import dev.whsp.data.PushWake
import dev.whsp.data.SessionState
import dev.whsp.data.searchTerms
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
    var updates = 0

    override suspend fun show(message: OpenedMessage, topicName: String) {
        shown += topicName to message.payload.body
    }

    override suspend fun showUpdate() {
        updates++
    }

    override fun cancel(ids: Collection<String>) {
        cancelled += ids
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PushWakeTest {
    private val inbox = FakeInbox()
    private val notifier = FakeNotifier()
    private val visibility = InboxVisibility()
    private val list = Any()
    private lateinit var backups: TopicKeyPair
    private lateinit var ci: TopicKeyPair

    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        backups = WhspCrypto.generateTopicKeyPair()
        ci = WhspCrypto.generateTopicKeyPair()
        body()
    }

    private fun TestScope.wake(session: FakeSession, notifiesLive: Boolean = true): PushWake =
        PushWake(session, inbox, notifier, backgroundScope, visibility, notifiesLive).also { runCurrent() }

    private fun unlocked(muted: Set<String> = emptySet()) = FakeSession(FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci"), muted))

    /** The app in the foreground, with an inbox list showing [shown] or on another screen. */
    private fun showing(shown: InboxShown? = null) {
        inbox.foreground = true
        if (shown != null) visibility.show(list, shown)
    }

    @Test
    fun `a wake-up notifies each new message opened here`() = test {
        inbox.add(backups, NotificationPayload(body = "old"))
        inbox.publish(backups, NotificationPayload(body = "backup finished"))
        inbox.publish(ci, NotificationPayload(title = "Deploy", body = "deploy failed", priority = 5))
        wake(unlocked()).wake()
        assertEquals(listOf("backups" to "backup finished", "ci" to "deploy failed"), notifier.shown.sortedBy { it.first })
    }

    @Test
    fun `a wake-up too old for the server posts the one update notification in place of messages`() = test {
        inbox.publish(backups, NotificationPayload(body = "backup finished"))
        inbox.refreshFails = ServerRefusal(426, ErrorCode.UPDATE_REQUIRED, ErrorCode.UPDATE_REQUIRED)
        val wake = wake(unlocked())
        wake.wake()
        wake.wake()
        assertEquals(2, notifier.updates)
        assertEquals(emptyList(), notifier.shown)
    }

    @Test
    fun `a muted topic posts nothing in the background or the foreground`() = test {
        val wake = wake(unlocked(muted = setOf(ci.topicId)))
        inbox.publish(ci, NotificationPayload(body = "muted"))
        wake.wake()
        showing()
        inbox.arrive(ci, NotificationPayload(body = "still muted"))
        runCurrent()
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `a showing app on another screen posts what arrives`() = test {
        wake(unlocked())
        showing()
        inbox.arrive(backups, NotificationPayload(body = "seen from settings"))
        runCurrent()
        assertEquals(listOf("backups" to "seen from settings"), notifier.shown)
    }

    @Test
    fun `the inbox on screen posts nothing whatever the topic`() = test {
        wake(unlocked())
        showing(InboxShown())
        inbox.arrive(backups, NotificationPayload(body = "seen in the inbox"))
        inbox.arrive(ci, NotificationPayload(body = "seen too"))
        runCurrent()
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `the inbox filtered to a topic posts the other topics`() = test {
        wake(unlocked())
        showing(InboxShown(CacheFilter(ci.topicId)))
        inbox.arrive(ci, NotificationPayload(body = "seen in the filtered inbox"))
        inbox.arrive(backups, NotificationPayload(body = "filtered out"))
        runCurrent()
        assertEquals(listOf("backups" to "filtered out"), notifier.shown)
    }

    @Test
    fun `the inbox showing high only posts what is lower`() = test {
        wake(unlocked())
        showing(InboxShown(CacheFilter(minPriority = 4)))
        inbox.arrive(backups, NotificationPayload(body = "urgent", priority = 5))
        inbox.arrive(backups, NotificationPayload(body = "routine", priority = 3))
        runCurrent()
        assertEquals(listOf("backups" to "routine"), notifier.shown)
    }

    @Test
    fun `the inbox searching posts what the search leaves out`() = test {
        wake(unlocked())
        showing(InboxShown(terms = searchTerms("deploy")))
        inbox.arrive(ci, NotificationPayload(title = "Deploy", body = "went out"))
        inbox.arrive(ci, NotificationPayload(body = "tests passed"))
        runCurrent()
        assertEquals(listOf("ci" to "tests passed"), notifier.shown)
    }

    @Test
    fun `a list pane beside an open message posts nothing`() = test {
        wake(unlocked())
        // On a wide window the list stays composed beside the message, so it still says what it shows.
        showing(InboxShown())
        inbox.arrive(backups, NotificationPayload(body = "seen beside the message"))
        runCurrent()
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `the inbox leaving the screen posts again`() = test {
        wake(unlocked())
        showing(InboxShown())
        visibility.hide(list)
        inbox.arrive(backups, NotificationPayload(body = "seen from a message"))
        runCurrent()
        assertEquals(listOf("backups" to "seen from a message"), notifier.shown)
    }

    @Test
    fun `a socket arrival and then its push give one notification`() = test {
        val wake = wake(unlocked())
        showing()
        inbox.arrive(backups, NotificationPayload(body = "once"))
        runCurrent()
        // The socket has cached it: the push's sync finds nothing new.
        wake.wake()
        runCurrent()
        assertEquals(listOf("backups" to "once"), notifier.shown)
    }

    @Test
    fun `a push in the foreground posts what its sync brings once`() = test {
        val wake = wake(unlocked())
        showing()
        inbox.publish(backups, NotificationPayload(body = "before the socket"))
        wake.wake()
        runCurrent()
        assertEquals(listOf("backups" to "before the socket"), notifier.shown)
    }

    @Test
    fun `a locked app opens nothing`() = test {
        val wake = wake(FakeSession(SessionState.Locked("alice@example.com")))
        inbox.publish(backups, NotificationPayload(body = "sealed"))
        wake.wake()
        showing()
        inbox.arrive(backups, NotificationPayload(body = "sealed live"))
        runCurrent()
        assertTrue(notifier.shown.isEmpty())
    }

    @Test
    fun `an app whose pushes show themselves posts nothing live`() = test {
        wake(unlocked(), notifiesLive = false)
        showing()
        inbox.arrive(backups, NotificationPayload(body = "shown by the extension"))
        runCurrent()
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
