package dev.whsp.client

import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** `follow` against a real server: the account socket's replay from a cursor, then its live changes, each with its cursor. */
class AccountSocketTest {
    @Test
    fun `the replay runs into live events with no gap and no duplicate`() = withRelay { relay ->
        val token = relay.signUp()
        val topics = listOf(relay.topic(token), relay.topic(token))
        val before = (1..30).map { relay.publish(topics[it % 2], "before $it") }

        val events = Channel<AccountEvent>(Channel.UNLIMITED)
        coroutineScope {
            val following = launch { relay.account.follow(token, since = 0).collect { events.send(it) } }
            // Published while the replay may still be going: each one comes once, in the replay or after it.
            val during = (1..30).map { relay.publish(topics[it % 2], "during $it") }
            val seen = mutableListOf<AccountEvent>()
            withTimeout(WAIT_MS) {
                while (seen.count { it.event is RelayMessage } < before.size + during.size) seen += events.receive()
            }

            val synced = seen.single { it.event is SyncedEvent }
            val replayed = seen.takeWhile { it !== synced }
            val live = seen.drop(replayed.size + 1)
            assertTrue(replayed.all { it.cursor <= synced.cursor } && live.all { it.cursor > synced.cursor }, "synced ends the replay at its cursor")
            val messages = seen.filter { it.event is RelayMessage }
            assertEquals((1L..60L).toList(), messages.map { it.cursor }, "every change once, in order")
            assertEquals((before + during).map { it.id }, messages.map { (it.event as RelayMessage).id })
            assertTrue(messages.all { it.cursor == (it.event as RelayMessage).seq })

            // Live from here, each change with its cursor: a removal, then a topic leaving the account.
            relay.relay.delete(topics[0], before[1].id, token)
            assertEquals(AccountEvent(RemovedEvent(before[1].id, topics[0], seq = 61), cursor = 61), withTimeout(WAIT_MS) { events.receive() })
            relay.account.unregisterTopic(token, topics[0])
            assertEquals(AccountEvent(TopicRemovedEvent(topics[0], seq = 62), cursor = 62), withTimeout(WAIT_MS) { events.receive() })
            following.cancel()
        }
    }

    @Test
    fun `reconnecting from the last cursor applied misses nothing and repeats nothing`() = withRelay { relay ->
        val token = relay.signUp()
        val topic = relay.topic(token)
        repeat(3) { relay.publish(topic, "m${it + 1}") }

        // The first connection stops once it has applied the second change.
        val applied = relay.account.follow(token, since = 0).first { it.cursor == 2L && it.event is RelayMessage }
        repeat(2) { relay.publish(topic, "m${it + 4}") }

        val resumed = withTimeout(WAIT_MS) {
            val events = mutableListOf<AccountEvent>()
            relay.account.follow(token, since = applied.cursor).first { event ->
                events += event
                event.event is SyncedEvent
            }
            events
        }
        assertEquals(listOf("message m3 3", "message m4 4", "message m5 5"), resumed.dropLast(1).map { it.event.brief() })
        assertEquals(AccountEvent(SyncedEvent(seq = 5), cursor = 5), resumed.last())
    }

    @Test
    fun `an account with nothing new replays only synced`() = withRelay { relay ->
        val token = relay.signUp()
        relay.publish(relay.topic(token), "m1")
        val first = withTimeout(WAIT_MS) { relay.account.follow(token, since = 1).first() }
        assertEquals(AccountEvent(SyncedEvent(seq = 1), cursor = 1), first)
    }

    // The refusals run many times over: an engine can lose the close frame that carries one (Darwin did, about once in a hundred
    // under the load of a full check), and the client must report the refusal each time, never a cancellation or a plain drop.

    @Test
    fun `a cursor the server can't serve is refused as cursor_expired every time`() = withRelay { relay ->
        val token = relay.signUp()
        relay.publish(relay.topic(token), "m1")
        repeat(REPEATS) {
            val refused = assertFailsWith<ServerRefusal> { withTimeout(WAIT_MS) { relay.account.follow(token, since = 5).toList() } }
            assertEquals(410 to ErrorCode.CURSOR_EXPIRED, refused.status to refused.code, "try $it")
        }
    }

    @Test
    fun `a revoked token is refused as invalid_token every time`() = withRelay { relay ->
        val token = relay.signUp()
        relay.account.logout(token)
        repeat(REPEATS) {
            val refused = assertFailsWith<ServerRefusal> { withTimeout(WAIT_MS) { relay.account.follow(token, since = 0).toList() } }
            assertEquals(401 to ErrorCode.INVALID_TOKEN, refused.status to refused.code, "try $it")
        }
    }

    @Test
    fun `signing out closes the connection as invalid_token`() = withRelay { relay ->
        repeat(REPEATS / 5) {
            val token = relay.signUp()
            relay.publish(relay.topic(token), "m1")
            val refused = assertFailsWith<ServerRefusal> {
                withTimeout(WAIT_MS) {
                    relay.account.follow(token, since = 0).collect { event ->
                        if (event.event is SyncedEvent) relay.account.logout(token)
                    }
                }
            }
            assertEquals(401 to ErrorCode.INVALID_TOKEN, refused.status to refused.code, "try $it")
        }
    }

    private companion object {
        const val REPEATS = 50
    }
}
