package dev.whsp.ui.inbox

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.core.NotificationPayload
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.WhspCrypto
import dev.whsp.data.CacheFilter
import dev.whsp.data.FakeSession
import dev.whsp.data.FakeTopics
import dev.whsp.data.InboxEvent
import dev.whsp.data.LiveStatus
import dev.whsp.data.WakeUps
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.components.feedback.LiveState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class InboxViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val inbox = FakeInbox()
    private val topics = FakeTopics()
    private lateinit var backups: TopicKeyPair
    private lateinit var ci: TopicKeyPair

    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        backups = WhspCrypto.generateTopicKeyPair()
        ci = WhspCrypto.generateTopicKeyPair()
        body()
    }

    private fun TestScope.model(muted: Set<String> = emptySet(), session: FakeSession = sessionWith(muted)): InboxViewModel =
        InboxViewModel(inbox, session, topics, UnconfinedTestDispatcher(testScheduler)).also {
            runCurrent()
        }

    private fun sessionWith(muted: Set<String>) = FakeSession(FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci"), muted))

    /** Opening runs only when [scheduler] is told to, so a test can hold it while time passes. */
    private class Held(val scheduler: TestCoroutineScheduler = TestCoroutineScheduler()) {
        val dispatcher = StandardTestDispatcher(scheduler)
    }

    /** A model whose opening is held: its first page is opened, then each later opening waits for [Held.scheduler]. */
    private fun TestScope.heldModel(held: Held): InboxViewModel {
        val session = FakeSession(FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci")))
        return InboxViewModel(inbox, session, topics, held.dispatcher).also { opened(held) }
    }

    private fun TestScope.opened(held: Held) {
        runCurrent()
        held.scheduler.runCurrent()
        runCurrent()
    }

    private fun InboxViewModel.bodies() = uiState.value.rows.map { (it as InboxRow.Opened).message.payload.body }

    @Test
    fun `the newest page opens first with its messages opened and named by topic`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        inbox.add(ci, NotificationPayload(title = "Deploy", body = "two"))
        val model = model()
        assertEquals(listOf("two", "one"), model.bodies())
        assertEquals("ci", (model.uiState.value.rows.first() as InboxRow.Opened).topicName)
        assertEquals(LiveState.Live, model.uiState.value.live)
        assertNull(model.uiState.value.empty)
    }

    @Test
    fun `a live message joins the top and a removed one leaves`() = test {
        val first = inbox.add(backups, NotificationPayload(body = "one"))
        val model = model()
        inbox.arrive(ci, NotificationPayload(body = "two"))
        runCurrent()
        assertEquals(listOf("two", "one"), model.bodies())
        inbox.events.emit(InboxEvent.Removed(setOf(first.id), emptyMap()))
        runCurrent()
        assertEquals(listOf("two"), model.bodies())
    }

    @Test
    fun `nearing the end of the list loads the next page`() = test {
        repeat(5) { inbox.add(backups, NotificationPayload(body = "m$it")) }
        val model = model()
        assertEquals(listOf("m4", "m3", "m2"), model.bodies())
        assertTrue(model.uiState.value.more)
        model.onVisible(0, 2)
        runCurrent()
        assertEquals(listOf("m4", "m3", "m2", "m1", "m0"), model.bodies())
        assertEquals(false, model.uiState.value.more)
    }

    @Test
    fun `far off messages let their plaintext go and open again when near`() = test {
        val many = FakeInbox(pageSize = 200)
        repeat(170) { many.add(backups, NotificationPayload(body = "m$it")) }
        val session = FakeSession(FakeInbox.unlocked(listOf(backups), listOf("backups")))
        val model = InboxViewModel(many, session, topics, UnconfinedTestDispatcher(testScheduler))
        runCurrent()
        model.onVisible(165, 169)
        runCurrent()
        assertIs<InboxRow.Sealed>(model.uiState.value.rows.first())
        assertIs<InboxRow.Opened>(model.uiState.value.rows.last())
        model.onVisible(0, 4)
        runCurrent()
        assertIs<InboxRow.Opened>(model.uiState.value.rows.first())
    }

    @Test
    fun `the topic and priority filters ask the server and unread only is kept here`() = test {
        inbox.add(backups, NotificationPayload(body = "read"), read = true)
        inbox.add(backups, NotificationPayload(body = "new"))
        inbox.add(ci, NotificationPayload(body = "urgent", priority = 5))
        val model = model()
        model.onFilter(InboxFilter(topic = backups.topicId))
        runCurrent()
        assertEquals(CacheFilter(backups.topicId, 1), inbox.pages.last().first)
        assertEquals(listOf("new", "read"), model.bodies())
        model.onFilter(InboxFilter(topic = backups.topicId, unreadOnly = true))
        runCurrent()
        assertEquals(listOf("new"), model.bodies())
        model.onFilter(InboxFilter(highOnly = true))
        runCurrent()
        assertEquals(CacheFilter(null, 4), inbox.pages.last().first)
        assertEquals(listOf("urgent"), model.bodies())
    }

    @Test
    fun `marking a message read takes it off the unread list`() = test {
        val message = inbox.add(backups, NotificationPayload(body = "new"))
        val model = model()
        model.onFilter(InboxFilter(unreadOnly = true))
        runCurrent()
        model.onMarkRead(message.id)
        runCurrent()
        assertEquals(InboxEmpty.NothingUnread, model.uiState.value.empty)
    }

    @Test
    fun `a muted topic's messages stay out of the list`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        inbox.add(ci, NotificationPayload(body = "two"))
        val model = model(muted = setOf(ci.topicId))
        assertEquals(listOf("one"), model.bodies())
        assertEquals(listOf("backups" to false, "ci" to true), model.uiState.value.topics.map { it.name to it.muted })
        assertFalse(model.uiState.value.topicMuted)
    }

    @Test
    fun `a muted topic comes after the others and picked shows its messages`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        inbox.add(ci, NotificationPayload(body = "two"))
        val model = model(session = FakeSession(FakeInbox.unlocked(listOf(ci, backups), listOf("ci", "backups"), setOf(ci.topicId))))
        assertEquals(listOf("backups", "ci"), model.uiState.value.topics.map { it.name })
        model.onFilter(InboxFilter(topic = ci.topicId))
        runCurrent()
        assertEquals(listOf("two"), model.bodies())
        assertTrue(model.uiState.value.topicMuted)
        assertNull(model.uiState.value.empty)
    }

    @Test
    fun `every topic muted shows all muted until one is picked`() = test {
        inbox.add(ci, NotificationPayload(body = "two"))
        val model = model(muted = setOf(backups.topicId, ci.topicId))
        assertEquals(InboxEmpty.AllMuted, model.uiState.value.empty)
        model.onFilter(InboxFilter(topic = ci.topicId))
        runCurrent()
        assertEquals(listOf("two"), model.bodies())
        assertNull(model.uiState.value.empty)
    }

    @Test
    fun `muting the picked topic keeps it picked and removing it lets go`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        inbox.add(ci, NotificationPayload(body = "two"))
        val session = sessionWith(emptySet())
        val model = model(session = session)
        model.onFilter(InboxFilter(topic = ci.topicId))
        runCurrent()
        session.state.value = FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci"), setOf(ci.topicId))
        runCurrent()
        assertEquals(ci.topicId, model.uiState.value.filter.topic)
        assertTrue(model.uiState.value.topicMuted)
        assertEquals(listOf("two"), model.bodies())
        session.state.value = FakeInbox.unlocked(listOf(backups), listOf("backups"))
        runCurrent()
        assertNull(model.uiState.value.filter.topic)
        assertEquals(listOf("one"), model.bodies())
    }

    @Test
    fun `unmute from the inbox unmutes the picked topic and keeps it picked`() = test {
        topics.vault.value = topics.vault.value?.copy(topics = listOf(FakeTopics.topic(ci.topicId, "ci", muted = true)))
        inbox.add(ci, NotificationPayload(body = "two"))
        val model = model(muted = setOf(ci.topicId))
        model.onFilter(InboxFilter(topic = ci.topicId))
        runCurrent()
        model.onUnmute()
        runCurrent()
        assertEquals(false, topics.vault.value?.topics?.single()?.muted)
        assertNull(model.uiState.value.unmuteError)
        assertEquals(ci.topicId, model.uiState.value.filter.topic)
    }

    @Test
    fun `an unmute refused says why and leaves the topic muted`() = test {
        topics.fails = ServerRefusal(409, ErrorCode.VAULT_CONFLICT, "conflict")
        val model = model(muted = setOf(ci.topicId))
        model.onFilter(InboxFilter(topic = ci.topicId))
        runCurrent()
        model.onUnmute()
        runCurrent()
        assertNotNull(model.uiState.value.unmuteError)
        assertFalse(model.uiState.value.unmuting)
        assertTrue(model.uiState.value.topicMuted)
    }

    @Test
    fun `the search finds words and tags through older pages`() = test {
        inbox.add(backups, NotificationPayload(body = "Disk full on nas", tags = listOf("disk")))
        repeat(4) { inbox.add(ci, NotificationPayload(body = "build $it")) }
        inbox.add(backups, NotificationPayload(title = "Café", body = "lunch"))
        val model = model()
        model.onQuery("#disk")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("Disk full on nas"), model.bodies())
        assertEquals(SearchState.Done, model.uiState.value.search?.state)
        assertEquals(6, model.uiState.value.search?.searched)
        model.onQuery("cafe")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("lunch"), model.bodies())
        model.onQuery("")
        runCurrent()
        assertNull(model.uiState.value.search)
        assertEquals(6, model.uiState.value.rows.size)
    }

    @Test
    fun `a search that finds nothing says so`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        val model = model()
        model.onQuery("nothing")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(InboxEmpty.NoMatches, model.uiState.value.empty)
    }

    @Test
    fun `a refused delete brings the message back with the reason`() = test {
        val message = inbox.add(backups, NotificationPayload(body = "one"))
        val model = model()
        inbox.deleteFails = true
        model.onDelete(message.id)
        runCurrent()
        assertEquals(listOf("one"), model.bodies())
        assertNotNull(model.uiState.value.deleteError)
        inbox.deleteFails = false
        model.onDelete(message.id)
        runCurrent()
        assertEquals(InboxEmpty.NoMessages, model.uiState.value.empty)
        assertNull(model.uiState.value.deleteError)
    }

    @Test
    fun `an empty vault teaches where messages come from`() = test {
        val model = InboxViewModel(inbox, FakeSession(FakeSession.unlocked("alice@example.com")), topics, UnconfinedTestDispatcher(testScheduler))
        runCurrent()
        assertEquals(InboxEmpty.NoTopics, model.uiState.value.empty)
    }

    @Test
    fun `the live dot says reconnecting only after the first connection`() = test {
        inbox.status.value = LiveStatus.Connecting
        val model = model()
        advanceTimeBy(1001)
        assertEquals(LiveState.Connecting, model.uiState.value.live)
        inbox.status.value = LiveStatus.Live
        runCurrent()
        inbox.status.value = LiveStatus.Offline
        runCurrent()
        advanceTimeBy(1001)
        assertEquals(LiveState.Reconnecting, model.uiState.value.live)
    }

    @Test
    fun `a quick connection goes live without a warning`() = test {
        inbox.status.value = LiveStatus.Connecting
        val model = model()
        assertEquals(LiveState.Waiting, model.uiState.value.live)
        advanceTimeBy(900)
        assertEquals(LiveState.Waiting, model.uiState.value.live)
        inbox.status.value = LiveStatus.Live
        runCurrent()
        advanceTimeBy(1000)
        assertEquals(LiveState.Live, model.uiState.value.live)
    }

    @Test
    fun `coming back to the app connects afresh rather than reconnecting`() = test {
        val model = model()
        inbox.status.value = LiveStatus.Paused
        runCurrent()
        assertEquals(LiveState.Waiting, model.uiState.value.live)
        inbox.status.value = LiveStatus.Connecting
        runCurrent()
        assertEquals(LiveState.Waiting, model.uiState.value.live)
        advanceTimeBy(1001)
        assertEquals(LiveState.Connecting, model.uiState.value.live)
    }

    @Test
    fun `a drop that lasts says reconnecting after the grace and stays until live`() = test {
        val model = model()
        inbox.status.value = LiveStatus.Offline
        runCurrent()
        assertEquals(LiveState.Waiting, model.uiState.value.live)
        advanceTimeBy(1001)
        assertEquals(LiveState.Reconnecting, model.uiState.value.live)
        inbox.status.value = LiveStatus.Connecting
        runCurrent()
        assertEquals(LiveState.Reconnecting, model.uiState.value.live)
        inbox.status.value = LiveStatus.Live
        runCurrent()
        assertEquals(LiveState.Live, model.uiState.value.live)
    }

    @Test
    fun `a live message joins the list once it's open and never as a blank row`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        val held = Held()
        val model = heldModel(held)
        inbox.arrive(ci, NotificationPayload(body = "two"))
        advanceTimeBy(200)
        runCurrent()
        assertEquals(listOf("one"), model.bodies())
        assertEquals(1, model.uiState.value.count)
        opened(held)
        assertEquals(listOf("two", "one"), model.bodies())
    }

    @Test
    fun `the message that reveals a topic made elsewhere opens once the vault names it`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        val session = FakeSession(FakeInbox.unlocked(listOf(backups), listOf("backups")))
        val model = InboxViewModel(inbox, session, topics, UnconfinedTestDispatcher(testScheduler)).also { runCurrent() }
        inbox.arrive(ci, NotificationPayload(body = "two"))
        runCurrent()
        assertEquals(listOf("one"), model.bodies())
        session.state.value = FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci"))
        runCurrent()
        assertEquals(listOf("two", "one"), model.bodies())
    }

    @Test
    fun `a live message slow to open takes its place after the delay`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        val held = Held()
        val model = heldModel(held)
        inbox.arrive(ci, NotificationPayload(body = "two"))
        advanceTimeBy(300)
        runCurrent()
        assertIs<InboxRow.Sealed>(model.uiState.value.rows.first())
        opened(held)
        assertEquals(listOf("two", "one"), model.bodies())
    }

    @Test
    fun `a filter change keeps the rows on screen until the new ones are open`() = test {
        inbox.add(backups, NotificationPayload(body = "old backup"))
        repeat(3) { inbox.add(ci, NotificationPayload(body = "build $it")) }
        val held = Held()
        val model = heldModel(held)
        assertEquals(listOf("build 2", "build 1", "build 0"), model.bodies())
        model.onFilter(InboxFilter(topic = backups.topicId))
        advanceTimeBy(200)
        runCurrent()
        assertEquals(backups.topicId, model.uiState.value.filter.topic)
        assertEquals(listOf("build 2", "build 1", "build 0"), model.bodies())
        assertFalse(model.uiState.value.opening)
        opened(held)
        assertEquals(listOf("old backup"), model.bodies())
        assertFalse(model.uiState.value.opening)
    }

    @Test
    fun `a filter change slow to open says so after the delay and keeps the rows`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        inbox.add(ci, NotificationPayload(body = "two", priority = 5))
        val held = Held()
        val model = heldModel(held)
        model.onFilter(InboxFilter(highOnly = true))
        advanceTimeBy(300)
        runCurrent()
        assertTrue(model.uiState.value.opening)
        assertEquals(listOf("two", "one"), model.bodies())
        opened(held)
        assertFalse(model.uiState.value.opening)
        assertEquals(listOf("two"), model.bodies())
    }

    @Test
    fun `the first page says it's opening only after the delay`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        val held = Held()
        val model = InboxViewModel(inbox, FakeSession(FakeInbox.unlocked(listOf(backups), listOf("backups"))), topics, held.dispatcher)
        advanceTimeBy(200)
        runCurrent()
        assertFalse(model.uiState.value.opening)
        assertFalse(model.uiState.value.loaded)
        advanceTimeBy(100)
        runCurrent()
        assertTrue(model.uiState.value.opening)
        opened(held)
        assertFalse(model.uiState.value.opening)
        assertTrue(model.uiState.value.loaded)
        assertEquals(listOf("one"), model.bodies())
    }

    @Test
    fun `a message arriving while the filter changes joins the new list`() = test {
        inbox.add(backups, NotificationPayload(body = "one"))
        val held = Held()
        val model = heldModel(held)
        model.onFilter(InboxFilter(topic = backups.topicId))
        runCurrent()
        inbox.arrive(backups, NotificationPayload(body = "two"))
        opened(held)
        opened(held)
        assertEquals(listOf("two", "one"), model.bodies())
    }

    @Test
    fun `the inbox says every place is taken only when it's the device cap`() = test {
        val wakeUps = WakeUps()
        val session = FakeSession(FakeInbox.unlocked(listOf(backups), listOf("backups")))
        val model = InboxViewModel(inbox, session, topics, UnconfinedTestDispatcher(testScheduler), wakeUps).also { runCurrent() }
        assertNull(model.uiState.value.devicesFull)
        wakeUps.refused(ServerRefusal(403, ErrorCode.DEVICE_LIMIT, "too many devices", limit = 3))
        assertEquals(DevicesFull(3), model.uiState.value.devicesFull)
        wakeUps.refused(ServerRefusal(400, ErrorCode.BAD_DEVICE, "bad device"))
        assertNull(model.uiState.value.devicesFull)
        wakeUps.refused(ServerRefusal(403, ErrorCode.DEVICE_LIMIT, "too many devices"))
        assertEquals(DevicesFull(null), model.uiState.value.devicesFull)
        wakeUps.clear()
        assertNull(model.uiState.value.devicesFull)
    }

    @Test
    fun `not now hides the full card until the server refuses this device again`() = test {
        val wakeUps = WakeUps()
        val session = FakeSession(FakeInbox.unlocked(listOf(backups), listOf("backups")))
        val model = InboxViewModel(inbox, session, topics, UnconfinedTestDispatcher(testScheduler), wakeUps).also { runCurrent() }
        val full = ServerRefusal(403, ErrorCode.DEVICE_LIMIT, "too many devices", limit = 3)
        wakeUps.refused(full)
        model.onHideDevicesFull()
        assertNull(model.uiState.value.devicesFull)
        wakeUps.clear()
        wakeUps.refused(full)
        assertEquals(DevicesFull(3), model.uiState.value.devicesFull)
    }
}
