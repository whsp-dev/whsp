package dev.whsp.ui.inbox

import dev.whsp.core.NotificationPayload
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.WhspCrypto
import dev.whsp.data.CacheFilter
import dev.whsp.data.FakeSession
import dev.whsp.data.InboxShown
import dev.whsp.data.InboxVisibility
import dev.whsp.data.SessionState
import dev.whsp.data.seenArriving
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeenArrivingTest {
    private val inbox = FakeInbox()
    private val visibility = InboxVisibility()
    private val list = Any()
    private lateinit var backups: TopicKeyPair
    private lateinit var ci: TopicKeyPair
    private lateinit var session: FakeSession

    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        backups = WhspCrypto.generateTopicKeyPair()
        ci = WhspCrypto.generateTopicKeyPair()
        session = FakeSession(FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci")))
        body()
    }

    private suspend fun seen(id: String?) = seenArriving(id, session, inbox, visibility)

    @Test
    fun `a message the inbox on screen shows is seen arriving`() = test {
        val message = inbox.arrive(backups, NotificationPayload(body = "live"))
        visibility.show(list, InboxShown())
        assertTrue(seen(message.id))
    }

    @Test
    fun `a message the filters leave out is not`() = test {
        val message = inbox.arrive(backups, NotificationPayload(body = "elsewhere"))
        visibility.show(list, InboxShown(CacheFilter(ci.topicId)))
        assertFalse(seen(message.id))
    }

    @Test
    fun `a message only a sync brings is matched after it`() = test {
        val message = inbox.publish(ci, NotificationPayload(body = "before the socket"))
        visibility.show(list, InboxShown(CacheFilter(ci.topicId)))
        assertTrue(seen(message.id))
    }

    @Test
    fun `nothing is seen arriving off the inbox or locked or unnamed`() = test {
        val message = inbox.arrive(backups, NotificationPayload(body = "live"))
        assertFalse(seen(message.id))
        visibility.show(list, InboxShown())
        assertFalse(seen(null))
        session = FakeSession(SessionState.Locked("alice@example.com"))
        assertFalse(seen(message.id))
    }
}
