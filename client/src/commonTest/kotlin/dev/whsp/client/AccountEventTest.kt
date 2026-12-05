package dev.whsp.client

import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AccountEventTest {
    @Test
    fun `each change on the account socket carries its seq as its cursor`() {
        val message = """{"type":"message","id":"m1","topic_id":"t1","version":1,"ciphertext":"c","created_at_ms":5,"seq":7}"""
        assertEquals(7L to "message c 7", AccountEvent.of(message)?.let { it.cursor to it.event.brief() })
        assertEquals(AccountEvent(TopicRemovedEvent("t1", 8), 8), AccountEvent.of("""{"type":"topic_removed","topic_id":"t1","seq":8}"""))
        assertEquals(AccountEvent(SyncedEvent(seq = 9), 9), AccountEvent.of("""{"type":"synced","seq":9}"""))
    }

    @Test
    fun `a frame with no cursor is skipped`() {
        for (frame in listOf("""{"type":"pong"}""", """{"type":"synced","topic_id":"t1"}""", """{"type":"reaction","seq":3}""", "not json")) {
            assertNull(AccountEvent.of(frame), frame)
        }
    }

    @Test
    fun `a change of a type this client doesn't know is left out of its sync page`() {
        val body = """{"changes":[{"type":"message","id":"m1","topic_id":"t1","version":1,"ciphertext":"c","created_at_ms":5,"seq":1},""" +
            """{"type":"reaction","id":"m1","seq":2},{"type":"removed","id":"m1","topic_id":"t1","seq":3}],"cursor":3,"more":false}"""
        assertEquals(listOf("message c 1", "removed m1 3"), decodeSyncPage(body).briefs())
        // A change of a type it knows that doesn't decode is the server's fault, not something to skip.
        assertFailsWith<IllegalArgumentException> { decodeSyncPage("""{"changes":[{"type":"removed","seq":1}],"cursor":1,"more":false}""") }
    }
}
