package dev.whsp.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val ROUNDS = 1000

@OptIn(ExperimentalCoroutinesApi::class)
class InboxSyncTest {
    private val server = FakeServer()
    private val feed = FakeFeed()
    private val made = memoryCache()
    private val cache = made.first

    @AfterTest
    fun close() = made.second.close()

    private suspend fun CoroutineScope.signedIn(): AccountSession {
        val session = AccountSession(server.client, MemorySecretStore(), MemoryPreferences(), this, iterations = ROUNDS)
        session.state.first { it != SessionState.Starting }
        session.signUp("alice@example.com", "correct horse battery staple", captchaToken = null)
        session.recoveryKeySaved()
        return session
    }

    private suspend fun TestScope.sync(): Pair<InboxSync, AccountSession> {
        val session = backgroundScope.signedIn()
        return InboxSync(feed, cache, session, backgroundScope, retry = { 1.seconds }) to session
    }

    private suspend fun InboxSync.seqs(filter: CacheFilter = CacheFilter.Everything, before: Long? = null) =
        page(filter, before).messages.map { it.message.seq }

    @Test
    fun `an empty cache starts from the newest page and never the whole history`() = runTest {
        repeat(120) { feed.store() }
        val (sync) = sync()
        sync.refresh()
        assertEquals(1, feed.histories.size)
        assertEquals((120L downTo 71L).toList(), sync.seqs())
        assertTrue(sync.ready.value)
    }

    @Test
    fun `refresh fetches only what changed since the cursor`() = runTest {
        feed.store()
        feed.store()
        val (sync) = sync()
        sync.refresh()
        feed.store()
        feed.remove("m1")
        sync.refresh()
        assertEquals(1, feed.histories.size)
        assertEquals(listOf<Long?>(3, 2), sync.seqs())
    }

    @Test
    fun `older pages come from the server below the floor and are kept for next time`() = runTest {
        repeat(120) { feed.store() }
        val (sync) = sync()
        sync.refresh()
        val older = sync.page(CacheFilter.Everything, 71)
        assertEquals((70L downTo 21L).toList(), older.messages.map { it.message.seq })
        assertTrue(older.more)
        assertEquals(2, feed.histories.size)
        // Read again: the cache is complete down to 21 now.
        assertEquals((70L downTo 21L).toList(), sync.seqs(before = 71))
        assertEquals(2, feed.histories.size)
        val last = sync.page(CacheFilter.Everything, 21)
        assertEquals((20L downTo 1L).toList(), last.messages.map { it.message.seq })
        assertFalse(last.more)
    }

    @Test
    fun `a filtered list pages from the server on its own`() = runTest {
        repeat(60) { feed.store(priority = if (it % 2 == 0) 5 else 2) }
        val (sync) = sync()
        sync.refresh()
        val urgent = sync.page(CacheFilter(minPriority = 4), null)
        assertTrue(urgent.messages.all { it.message.priority == 5 })
        assertEquals(30, urgent.messages.size)
        assertEquals(CacheFilter(minPriority = 4), feed.histories.last().second)
    }

    @Test
    fun `the socket follows the account while the app is showing`() = runTest {
        feed.store()
        val (sync) = sync()
        sync.foreground = true
        runCurrent()
        assertEquals(LiveStatus.Live, sync.status.value)
        val events = mutableListOf<InboxEvent>()
        backgroundScope.launch { sync.events.collect { events += it } }
        runCurrent()
        feed.store()
        feed.remove("m1")
        runCurrent()
        assertEquals(listOf<Long?>(2), sync.seqs())
        assertEquals(listOf(InboxEvent.Added(listOf(message(2))), InboxEvent.Removed(setOf("m1"), emptyMap())), events)
        sync.foreground = false
        runCurrent()
        assertEquals(LiveStatus.Offline, sync.status.value)
    }

    @Test
    fun `a dropped socket reconnects from the cursor after a wait`() = runTest {
        val (sync) = sync()
        sync.foreground = true
        runCurrent()
        feed.drop()
        runCurrent()
        assertEquals(LiveStatus.Offline, sync.status.value)
        feed.store()
        advanceTimeBy(1.5.seconds)
        runCurrent()
        assertEquals(2, feed.connections)
        // The replayed message is of a topic the empty vault lacks, so the vault is fetched (on the fake engine's own thread) first.
        sync.status.first { it == LiveStatus.Live }
        assertEquals(listOf<Long?>(1), sync.seqs())
    }

    @Test
    fun `an expired cursor drops the cache and starts over`() = runTest {
        repeat(3) { feed.store() }
        val (sync) = sync()
        sync.refresh()
        feed.cursorExpired = true
        sync.refresh()
        assertEquals(2, feed.histories.size)
        assertEquals(listOf<Long?>(3, 2, 1), sync.seqs())
    }

    @Test
    fun `a refused token locks the session saying it ended`() = runTest {
        val (sync, session) = sync()
        feed.tokenRevoked = true
        sync.foreground = true
        runCurrent()
        assertEquals(SessionState.Locked("alice@example.com", expired = true), session.state.value)
        assertEquals(LiveStatus.Offline, sync.status.value)
    }

    @Test
    fun `signing out deletes the cache and another account starts afresh`() = runTest {
        feed.store()
        val session = backgroundScope.signedIn()
        val forgetting =
            AccountSession(server.client, MemorySecretStore(), MemoryPreferences(), backgroundScope, forgetCache = { cache.destroy() }, iterations = ROUNDS)
        forgetting.state.first { it != SessionState.Starting }
        forgetting.signIn("alice@example.com", "correct horse battery staple")
        val sync = InboxSync(feed, cache, forgetting, backgroundScope, retry = { 1.seconds })
        sync.refresh()
        assertEquals(listOf<Long?>(1), sync.seqs())
        forgetting.signOut()
        assertIs<SessionState.SignedOut>(forgetting.state.value)
        assertEquals(null, cache.open("anyone"))
        session.signOut()
    }
}
