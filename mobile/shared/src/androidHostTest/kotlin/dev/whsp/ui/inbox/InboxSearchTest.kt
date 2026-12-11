package dev.whsp.ui.inbox

import dev.whsp.core.NotificationPayload
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.WhspCrypto
import dev.whsp.data.FakeSession
import dev.whsp.data.FakeTopics
import dev.whsp.data.InboxEvent
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.message.MessageHandoff
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The inbox's search: over what's loaded, then on through older pages ([FakeInbox] has three messages to a page). */
@OptIn(ExperimentalCoroutinesApi::class)
class InboxSearchTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val inbox = FakeInbox()
    private val handoff = MessageHandoff()
    private lateinit var backups: TopicKeyPair
    private lateinit var ci: TopicKeyPair
    private lateinit var session: FakeSession

    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        backups = WhspCrypto.generateTopicKeyPair()
        ci = WhspCrypto.generateTopicKeyPair()
        session = FakeSession(vault())
        body()
    }

    private fun vault(vararg muted: TopicKeyPair) = FakeInbox.unlocked(listOf(backups, ci), listOf("backups", "ci"), muted.map { it.topicId }.toSet())

    private fun TestScope.model(opening: CoroutineDispatcher = UnconfinedTestDispatcher(testScheduler), searchMatches: Int = InboxViewModel.SEARCH_MATCHES) =
        InboxViewModel(inbox, session, FakeTopics(), opening, handoff = handoff, searchMatches = searchMatches).also { runCurrent() }

    private fun TestScope.search(model: InboxViewModel, text: String) {
        model.onQuery(text)
        advanceTimeBy(300)
        runCurrent()
    }

    private suspend fun send(topic: TopicKeyPair, count: Int, body: String = "x") = repeat(count) { inbox.add(topic, NotificationPayload(body = "$body$it")) }

    /** The search's state, how many it found and how many it looked at. */
    private fun InboxViewModel.found() = uiState.value.run { Triple(search?.state, rows.size, search?.searched) }

    @Test
    fun `a search resumed after a page failed ends done`() = test {
        send(backups, 9)
        val model = model()
        inbox.pageFails = true
        search(model, "x")
        assertEquals(Triple(SearchState.Stopped, 3, 3), model.found())
        inbox.pageFails = false
        model.onResumeSearch()
        runCurrent()
        assertEquals(Triple(SearchState.Done, 9, 9), model.found())
    }

    @Test
    fun `a search after a page failed to load as the reader scrolled ends done`() = test {
        send(backups, 9)
        val model = model()
        inbox.pageFails = true
        model.onVisible(0, 2)
        runCurrent()
        assertNotNull(model.uiState.value.olderError)
        inbox.pageFails = false
        search(model, "x")
        assertEquals(Triple(SearchState.Done, 9, 9), model.found())
    }

    @Test
    fun `a search resumed after a filter failed to load looks through that filter's own list`() = test {
        send(ci, 4)
        send(backups, 5)
        val model = model()
        model.onFilter(InboxFilter(topic = backups.topicId))
        runCurrent()
        search(model, "x")
        assertEquals(Triple(SearchState.Done, 5, 5), model.found())
        inbox.pageFails = true
        model.onFilter(InboxFilter())
        runCurrent()
        assertEquals(Triple(SearchState.Stopped, 0, 0), model.found())
        inbox.pageFails = false
        model.onResumeSearch()
        runCurrent()
        assertEquals(Triple(SearchState.Done, 9, 9), model.found())
    }

    @Test
    fun `turning unread only off looks at the read messages too`() = test {
        repeat(3) { inbox.add(backups, NotificationPayload(body = "x$it"), read = it != 2) }
        val model = model()
        model.onFilter(InboxFilter(unreadOnly = true))
        runCurrent()
        search(model, "x")
        assertEquals(Triple(SearchState.Done, 1, 1), model.found())
        model.onFilter(InboxFilter())
        runCurrent()
        assertEquals(Triple(SearchState.Done, 3, 3), model.found())
    }

    @Test
    fun `resuming twice finds each message once and stop after the end changes nothing`() = test {
        send(backups, 9)
        val held = TestCoroutineScheduler()
        val model = model(StandardTestDispatcher(held))
        held.runCurrent()
        runCurrent()
        search(model, "x")
        model.onStopSearch()
        model.onResumeSearch()
        model.onResumeSearch()
        repeat(20) {
            held.runCurrent()
            runCurrent()
        }
        assertEquals(Triple(SearchState.Done, 9, 9), model.found())
        assertEquals(9, model.uiState.value.rows.map { it.id }.toSet().size)
        model.onStopSearch()
        assertEquals(SearchState.Done, model.uiState.value.search?.state)
    }

    @Test
    fun `a live message slow to open is found once`() = test {
        send(backups, 2)
        val held = TestCoroutineScheduler()
        val model = model(StandardTestDispatcher(held))
        held.runCurrent()
        runCurrent()
        inbox.arrive(backups, NotificationPayload(body = "x live"))
        advanceTimeBy(300)
        runCurrent()
        search(model, "x")
        repeat(20) {
            held.runCurrent()
            runCurrent()
        }
        assertEquals(Triple(SearchState.Done, 3, 3), model.found())
    }

    @Test
    fun `a muted topic's messages are neither found nor counted until it is unmuted`() = test {
        send(backups, 2)
        session.state.value = vault(ci)
        val model = model()
        search(model, "x")
        inbox.arrive(ci, NotificationPayload(body = "x live"))
        runCurrent()
        assertEquals(Triple(SearchState.Done, 2, 2), model.found())
        session.state.value = vault()
        runCurrent()
        assertEquals(Triple(SearchState.Done, 3, 3), model.found())
        session.state.value = vault(ci)
        runCurrent()
        assertEquals(Triple(SearchState.Done, 2, 2), model.found())
    }

    @Test
    fun `unmuting the topic picked does not start a stopped search again`() = test {
        send(ci, 9)
        session.state.value = vault(ci)
        val model = model()
        model.onFilter(InboxFilter(topic = ci.topicId))
        runCurrent()
        inbox.pageFails = true
        search(model, "x")
        inbox.pageFails = false
        session.state.value = vault()
        runCurrent()
        assertEquals(Triple(SearchState.Stopped, 3, 3), model.found())
    }

    @Test
    fun `the same words typed differently do not start the search again`() = test {
        send(backups, 9)
        val model = model()
        inbox.pageFails = true
        search(model, "x")
        inbox.pageFails = false
        search(model, "X ")
        assertEquals(Triple(SearchState.Stopped, 3, 3), model.found())
    }

    @Test
    fun `a search stopped while a filter loads stays stopped`() = test {
        send(backups, 9)
        val held = TestCoroutineScheduler()
        val model = model(StandardTestDispatcher(held))
        held.runCurrent()
        runCurrent()
        search(model, "x")
        model.onFilter(InboxFilter(highOnly = true))
        model.onFilter(InboxFilter(topic = backups.topicId))
        model.onStopSearch()
        repeat(20) {
            held.runCurrent()
            runCurrent()
        }
        assertEquals(Triple(SearchState.Stopped, 0, 0), model.found())
    }

    @Test
    fun `the searched number follows messages that arrive and leave`() = test {
        val first = inbox.add(backups, NotificationPayload(body = "x"))
        val model = model()
        search(model, "x")
        inbox.arrive(backups, NotificationPayload(body = "x live"))
        runCurrent()
        assertEquals(Triple(SearchState.Done, 2, 2), model.found())
        inbox.events.emit(InboxEvent.Removed(setOf(first.id), emptyMap()))
        runCurrent()
        assertEquals(Triple(SearchState.Done, 1, 1), model.found())
    }

    @Test
    fun `a message found far down the list is handed over open`() = test {
        inbox.add(backups, NotificationPayload(body = "deep"))
        send(ci, 200)
        val model = model()
        search(model, "deep")
        val deep = model.uiState.value.rows.single()
        model.onOpen(deep.id)
        assertEquals("deep", handoff.take(deep.id)?.payload?.body)
    }

    @Test
    fun `a search that finds a lot pauses and goes on only when asked`() = test {
        send(backups, 15)
        val model = model(searchMatches = 4)
        search(model, "x")
        assertEquals(Triple(SearchState.Paused, 6, 6), model.found())
        assertTrue(model.uiState.value.countMore)
        val asked = inbox.pages.size
        model.onVisible(0, 5)
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(asked, inbox.pages.size)
        // As many again from there, not from the start.
        model.onResumeSearch()
        runCurrent()
        assertEquals(Triple(SearchState.Paused, 12, 12), model.found())
        model.onResumeSearch()
        runCurrent()
        assertEquals(Triple(SearchState.Done, 15, 15), model.found())
        assertFalse(model.uiState.value.countMore)
    }

    @Test
    fun `a search that finds its last match at the limit is done`() = test {
        send(backups, 6)
        val model = model(searchMatches = 6)
        search(model, "x")
        assertEquals(Triple(SearchState.Done, 6, 6), model.found())
    }

    @Test
    fun `a paused search takes messages in and lets them go without going on`() = test {
        send(backups, 9)
        val model = model(searchMatches = 3)
        search(model, "x")
        assertEquals(Triple(SearchState.Paused, 3, 3), model.found())
        val live = inbox.arrive(backups, NotificationPayload(body = "x live"))
        runCurrent()
        assertEquals(Triple(SearchState.Paused, 4, 4), model.found())
        inbox.events.emit(InboxEvent.Removed(model.uiState.value.rows.map { it.id }.toSet() + live.id, emptyMap()))
        runCurrent()
        assertEquals(Triple(SearchState.Paused, 0, 0), model.found())
        assertEquals(InboxEmpty.NoMatches, model.uiState.value.empty)
    }

    @Test
    fun `a new query starts with a whole allowance`() = test {
        send(backups, 15)
        val model = model(searchMatches = 4)
        search(model, "x")
        model.onResumeSearch()
        runCurrent()
        assertEquals(12, model.uiState.value.rows.size)
        search(model, "x1")
        // All 12 loaded are looked through at once: x10 to x14 are found.
        assertEquals(Triple(SearchState.Paused, 5, 12), model.found())
    }
}
