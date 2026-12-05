package dev.whsp.client

import dev.whsp.core.SyncPage
import kotlinx.coroutines.flow.toList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** `sync` against a real server: `GET /v1/account/sync`, page after page. */
class SyncTest {
    @Test
    fun `sync pages until more is false and each page carries its cursor`() = withRelay { relay ->
        val token = relay.signUp()
        val topic = relay.topic(token)
        repeat(5) { relay.publish(topic, "m${it + 1}") }

        val pages = relay.account.sync(token, since = 0, limit = 2).toList()
        assertEquals(listOf(listOf("message m1 1", "message m2 2"), listOf("message m3 3", "message m4 4"), listOf("message m5 5")), pages.map { it.briefs() })
        assertEquals(listOf(2L, 4L, 5L), pages.map { it.cursor })
        assertEquals(listOf(true, true, false), pages.map { it.more })

        // Nothing new since the last cursor: one empty page that keeps it.
        assertEquals(listOf(SyncPage(emptyList(), cursor = 5, more = false)), relay.account.sync(token, since = 5).toList())
    }

    @Test
    fun `a page that ends at the newest change is the last one`() = withRelay { relay ->
        val token = relay.signUp()
        val topic = relay.topic(token)
        repeat(4) { relay.publish(topic, "m${it + 1}") }

        val pages = relay.account.sync(token, since = 0, limit = 2).toList()
        assertEquals(listOf(2L to true, 4L to false), pages.map { it.cursor to it.more })
        val rest = relay.account.sync(token, since = 2, limit = 2).toList()
        assertEquals(listOf(listOf("message m3 3", "message m4 4")), rest.map { it.briefs() })
    }

    @Test
    fun `sync carries removals and a topic leaving the account in order`() = withRelay { relay ->
        val token = relay.signUp()
        val topic = relay.topic(token)
        val first = relay.publish(topic, "m1")
        relay.publish(topic, "m2")
        val start = relay.account.sync(token, since = 0).toList().last().cursor

        relay.relay.delete(topic, first.id, token)
        relay.account.unregisterTopic(token, topic)
        val delta = relay.account.sync(token, since = start).toList().single()
        assertEquals(listOf("removed ${first.id} 3", "topic_removed 4"), delta.briefs())
        assertEquals(4L, delta.cursor)
    }

    @Test
    fun `a cursor the server can't serve is refused as cursor_expired`() = withRelay { relay ->
        val token = relay.signUp()
        relay.publish(relay.topic(token), "m1")
        // Newer than the account's newest change: another server's cursor, or one from before its database was replaced.
        val refused = assertFailsWith<ServerRefusal> { relay.account.sync(token, since = 2).toList() }
        assertEquals(410 to ErrorCode.CURSOR_EXPIRED, refused.status to refused.code)
    }

    @Test
    fun `sync with a revoked token is refused as invalid_token`() = withRelay { relay ->
        val token = relay.signUp()
        relay.account.logout(token)
        val refused = assertFailsWith<ServerRefusal> { relay.account.sync(token, since = 0).toList() }
        assertEquals(401 to ErrorCode.INVALID_TOKEN, refused.status to refused.code)
    }
}
