package dev.whsp.data

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import io.ktor.http.toHttpDate
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val ROUNDS = 1000

@OptIn(ExperimentalCoroutinesApi::class)
class InboxSyncTest {
    private val server = FakeServer()
    private val feed = FakeFeed()

    /** The phone's own clock, moved by [pass] along with the test's time. */
    private var deviceMs = SENT_MS
    private val clock = ServerClock { deviceMs }
    private val made = memoryCache(clock::now)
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
        return InboxSync(feed, cache, session, backgroundScope, retry = { 1.seconds }, clock = clock) to session
    }

    /** Lets [ms] go by on the phone's clock and the test's timers alike. */
    private fun TestScope.pass(ms: Long) {
        deviceMs += ms
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun TestScope.events(sync: InboxSync): List<InboxEvent> {
        val events = mutableListOf<InboxEvent>()
        backgroundScope.launch { sync.events.collect { events += it } }
        runCurrent()
        return events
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
        assertEquals(LiveStatus.Paused, sync.status.value)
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

    /** Waits for the vault reads to reach [count], then a moment more, so one too many shows: they run on the fake engine's thread. */
    private suspend fun vaultReads(count: Int): Int = withContext(Dispatchers.Default) {
        withTimeout(5.seconds) { while (server.vaultReads < count) delay(5) }
        delay(100)
        server.vaultReads
    }

    @Test
    fun `a message of a topic the vault lacks fetches the vault once until the socket drops`() = runTest {
        val (sync) = sync()
        sync.foreground = true
        sync.status.first { it == LiveStatus.Live }
        val reads = server.vaultReads
        feed.store("made-elsewhere")
        feed.store("made-elsewhere")
        runCurrent()
        assertEquals(reads + 1, vaultReads(reads + 1))
        // The fetch didn't bring it (it failed, say): after a drop, its next message asks again.
        feed.drop()
        runCurrent()
        advanceTimeBy(1.5.seconds)
        sync.status.first { it == LiveStatus.Live }
        feed.store("made-elsewhere")
        runCurrent()
        assertEquals(reads + 2, vaultReads(reads + 2))
    }

    @Test
    fun `a history page with a topic the vault lacks fetches the vault`() = runTest {
        feed.store("older-elsewhere")
        repeat(60) { feed.store("made-elsewhere") }
        val (sync) = sync()
        val reads = server.vaultReads
        // The newest page fills the cache: one topic it lacks.
        sync.refresh()
        assertEquals(reads + 1, vaultReads(reads + 1))
        // The page below it comes from the server, with another.
        val newest = sync.seqs()
        assertEquals(listOf<Long?>(1), sync.seqs(before = newest.last()).takeLast(1))
        assertEquals(reads + 2, vaultReads(reads + 2))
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

    /** An inbox that tells what it heard of topics leaving into [suspected], and of starting over into [startsOver]. */
    private val suspected = mutableListOf<Set<String>>()
    private var startsOver = 0

    private suspend fun TestScope.telling(): InboxSync = InboxSync(
        feed,
        cache,
        backgroundScope.signedIn(),
        backgroundScope,
        retry = { 1.seconds },
        clock = clock,
        topicsSuspected = { suspected += it },
        startedOver = { startsOver++ },
    )

    @Test
    fun `a topic that leaves the account is told of for the topics to check`() = runTest {
        feed.store("ta")
        val sync = telling()
        sync.foreground = true
        sync.status.first { it == LiveStatus.Live }
        feed.removeTopic("ta")
        runCurrent()
        assertEquals(listOf(setOf("ta")), suspected)
    }

    @Test
    fun `a topic page the server refuses as unknown is told of for the topics to check`() = runTest {
        repeat(3) { feed.store("ta") }
        val sync = telling()
        // Nothing cached yet, so the topic's page goes to the server.
        feed.unknownTopic = "ta"
        val refused = assertFailsWith<ServerRefusal> { sync.page(CacheFilter("ta"), before = null) }
        assertEquals(ErrorCode.UNKNOWN_TOPIC, refused.code)
        assertEquals(listOf(setOf("ta")), suspected)
    }

    @Test
    fun `an expired cursor tells that the inbox started over`() = runTest {
        val sync = telling()
        sync.refresh()
        feed.cursorExpired = true
        sync.refresh()
        assertEquals(1, startsOver)
    }

    @Test
    fun `a refused token locks the session saying it ended`() = runTest {
        val (sync, session) = sync()
        feed.tokenRevoked = true
        sync.foreground = true
        runCurrent()
        assertEquals(SessionState.Locked("alice@example.com", expired = true), session.state.value)
        assertEquals(LiveStatus.Paused, sync.status.value)
    }

    @Test
    fun `a socket closed as too old for the server stops following and opens the update`() = runTest {
        val session = backgroundScope.signedIn()
        var told = 0
        val sync = InboxSync(feed, cache, session, backgroundScope, retry = { 1.seconds }, clock = clock, updateRequired = { told++ })
        feed.updateRequired = true
        sync.foreground = true
        runCurrent()
        advanceTimeBy(10_000)
        // Ten seconds of one-second retries, and it was told once: it stopped at the first.
        assertEquals(1, told)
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

    @Test
    fun `a message leaves the lists when it falls due with no connection`() = runTest {
        feed.store(expiresAtMs = SENT_MS + HOUR_MS)
        feed.store()
        val (sync) = sync()
        sync.refresh()
        val events = events(sync)
        feed.unreachable = true
        assertEquals(listOf<Long?>(2, 1), sync.seqs())

        pass(HOUR_MS - 1)
        assertEquals(emptyList(), events)
        pass(1)
        assertEquals(listOf<InboxEvent>(InboxEvent.Removed(setOf("m1"), emptyMap())), events)
        assertEquals(listOf<Long?>(2), sync.seqs())
        assertEquals(emptyList(), sync.get(listOf("m1")))
        assertEquals(1, cache.unreadCount())
    }

    @Test
    fun `a due message stays stored for a day unless the server removes it first`() = runTest {
        feed.store(expiresAtMs = SENT_MS + HOUR_MS)
        feed.store(expiresAtMs = SENT_MS + HOUR_MS)
        val (sync) = sync()
        sync.refresh()
        pass(HOUR_MS)
        assertEquals(listOf("m1", "m2"), stored(made.second, listOf("m1", "m2")).map { it.message.id })

        // The server's removal deletes it at once; the other waits out the grace.
        feed.remove("m1")
        sync.refresh()
        assertEquals(listOf("m2"), stored(made.second, listOf("m1", "m2")).map { it.message.id })
        pass(EXPIRY_GRACE_MS)
        sync.foreground = true
        runCurrent()
        assertEquals(emptyList(), stored(made.second, listOf("m2")))
    }

    @Test
    fun `the timer wakes for a new message due sooner than the next one cached`() = runTest {
        feed.store(expiresAtMs = SENT_MS + 3 * HOUR_MS)
        val (sync) = sync()
        sync.refresh()
        feed.store(expiresAtMs = SENT_MS + HOUR_MS)
        sync.refresh()
        val events = events(sync)
        pass(HOUR_MS)
        assertEquals(listOf<InboxEvent>(InboxEvent.Removed(setOf("m2"), emptyMap())), events)
        pass(2 * HOUR_MS)
        assertEquals(InboxEvent.Removed(setOf("m1"), emptyMap()), events.last())
    }

    @Test
    fun `a message already due when it arrives is never shown`() = runTest {
        val (sync) = sync()
        sync.foreground = true
        runCurrent()
        val events = events(sync)
        feed.store(expiresAtMs = SENT_MS)
        runCurrent()
        assertEquals(emptyList(), events)
        assertEquals(emptyList(), sync.seqs())
    }

    @Test
    fun `expiry goes by the server's time when the phone's clock is slow`() = runTest {
        feed.store(expiresAtMs = SENT_MS + HOUR_MS)
        // The phone is two hours behind the server, as an answer's Date says.
        deviceMs = SENT_MS - 2 * HOUR_MS
        clock.observe(httpDate(SENT_MS))
        val (sync) = sync()
        sync.refresh()
        assertEquals(2 * HOUR_MS + 500, cache.clockOffset())
        pass(HOUR_MS - 501)
        assertEquals(listOf<Long?>(1), sync.seqs())
        pass(1)
        assertEquals(emptyList(), sync.seqs())
    }

    @Test
    fun `while the socket is live the clock deletes nothing and the server's removal does`() = runTest {
        feed.store(expiresAtMs = SENT_MS + HOUR_MS)
        val (sync) = sync()
        sync.foreground = true
        runCurrent()
        assertEquals(LiveStatus.Live, sync.status.value)
        pass(HOUR_MS + EXPIRY_GRACE_MS)
        assertEquals(emptyList(), sync.seqs())
        assertEquals(listOf("m1"), stored(made.second, listOf("m1")).map { it.message.id })
        feed.remove("m1")
        runCurrent()
        assertEquals(emptyList(), stored(made.second, listOf("m1")))
    }

    @Test
    fun `the clock offset is written again only when it moves by a second or more`() = runTest {
        clock.observe(httpDate(SENT_MS))
        val (sync) = sync()
        sync.refresh()
        assertEquals(500L, cache.clockOffset())
        deviceMs += 5
        clock.observe(httpDate(SENT_MS))
        feed.store()
        sync.refresh()
        assertEquals(500L, cache.clockOffset())
        deviceMs -= 2_005
        clock.observe(httpDate(SENT_MS))
        feed.store()
        sync.refresh()
        assertEquals(2_500L, cache.clockOffset())
    }

    @Test
    fun `a phone clock set forward less than a day hides early but deletes nothing`() = runTest {
        feed.store(expiresAtMs = SENT_MS + HOUR_MS)
        clock.observe(httpDate(SENT_MS))
        val (sync, session) = sync()
        sync.refresh()
        assertEquals(500L, cache.clockOffset())
        // Offline, the clock jumps 20 hours ahead and the app starts again: it has only the offset kept with the cache.
        feed.unreachable = true
        deviceMs += 20 * HOUR_MS
        val restarted = ServerClock { deviceMs }
        val later = InboxSync(feed, SqlMessageCache(made.second, Dispatchers.Unconfined, restarted::now), session, backgroundScope, clock = restarted)
        later.foreground = true
        runCurrent()
        assertEquals(emptyList(), later.seqs())
        assertEquals(listOf("m1"), stored(made.second, listOf("m1")).map { it.message.id })
        // An answer says what time it really is: the message the server still holds shows again on the next start.
        restarted.observe(httpDate(SENT_MS + 30 * 60_000))
        val again = InboxSync(feed, SqlMessageCache(made.second, Dispatchers.Unconfined, restarted::now), session, backgroundScope, clock = restarted)
        assertEquals(listOf<Long?>(1), again.seqs())
    }
}

private fun httpDate(ms: Long): String = GMTDate(ms).toHttpDate()
