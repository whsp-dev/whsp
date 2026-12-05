package dev.whsp.client

import dev.whsp.core.MessagePage
import dev.whsp.core.WhspCrypto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** `history` against a real server: `GET /v1/account/messages`, newest first, a page at a time, filtered on the server. */
class HistoryTest {
    /** [first] and every page older than it, each asked for with `before` set to the last message's number. */
    private suspend fun allPages(first: MessagePage, next: suspend (before: Long) -> MessagePage): List<MessagePage> {
        val pages = mutableListOf(first)
        while (pages.last().more) pages += next(checkNotNull(pages.last().messages.last().seq))
        return pages
    }

    @Test
    fun `history pages newest first until more is false`() = withRelay { relay ->
        val token = relay.signUp()
        val topic = relay.topic(token)
        repeat(5) { relay.publish(topic, "m${it + 1}") }

        val first = relay.account.history(token, limit = 2)
        val pages = allPages(first) { before -> relay.account.history(token, before = before, limit = 2) }
        assertEquals(listOf(listOf("m5", "m4"), listOf("m3", "m2"), listOf("m1")), pages.map { page -> page.messages.map { it.ciphertext } })
        assertEquals(listOf(true, true, false), pages.map { it.more })
        // Each page carries the account's newest change, the cursor sync carries on from.
        assertEquals(setOf(5L), pages.map { it.cursor }.toSet())
    }

    @Test
    fun `a message arriving between pages never shifts the older ones`() = withRelay { relay ->
        val token = relay.signUp()
        val topic = relay.topic(token)
        repeat(4) { relay.publish(topic, "m${it + 1}") }

        val first = relay.account.history(token, limit = 2)
        relay.publish(topic, "m5")
        val second = relay.account.history(token, before = checkNotNull(first.messages.last().seq), limit = 2)
        assertEquals(listOf("m2", "m1"), second.messages.map { it.ciphertext })
        assertEquals(false, second.more)
        assertEquals(5L, second.cursor)
    }

    @Test
    fun `history filters by topic and by priority on the server`() = withRelay { relay ->
        val token = relay.signUp()
        val alerts = relay.topic(token)
        val chatter = relay.topic(token)
        for (priority in 1..5) {
            relay.publish(alerts, "alert $priority", priority = priority)
            relay.publish(chatter, "chatter $priority", priority = priority)
        }

        val ofAlerts = relay.account.history(token, topic = alerts)
        assertEquals((5 downTo 1).map { "alert $it" }, ofAlerts.messages.map { it.ciphertext })
        val urgent = relay.account.history(token, minPriority = 4)
        assertEquals(listOf("chatter 5", "alert 5", "chatter 4", "alert 4"), urgent.messages.map { it.ciphertext })

        // Both at once page the same way.
        val first = relay.account.history(token, limit = 1, topic = chatter, minPriority = 4)
        val pages = allPages(first) { before -> relay.account.history(token, before = before, limit = 1, topic = chatter, minPriority = 4) }
        assertEquals(listOf("chatter 5", "chatter 4"), pages.flatMap { page -> page.messages.map { it.ciphertext } })
    }

    @Test
    fun `a topic the account doesn't hold or that isn't a topic id is refused`() = withRelay { relay ->
        val token = relay.signUp()
        val elsewhere = relay.topic(relay.signUp())
        val notHeld = assertFailsWith<ServerRefusal> { relay.account.history(token, topic = elsewhere) }
        assertEquals(404 to ErrorCode.UNKNOWN_TOPIC, notHeld.status to notHeld.code)
        val malformed = assertFailsWith<ServerRefusal> { relay.account.history(token, topic = "not-a-topic") }
        assertEquals(400 to ErrorCode.BAD_TOPIC_ID, malformed.status to malformed.code)
        val unknown = WhspCrypto.generateTopicKeyPair().topicId
        assertTrue(assertFailsWith<ServerRefusal> { relay.account.history(token, topic = unknown) }.code == ErrorCode.UNKNOWN_TOPIC)
    }

    @Test
    fun `an account with no messages has one empty page`() = withRelay { relay ->
        val token = relay.signUp()
        assertEquals(MessagePage(emptyList(), cursor = 0, more = false), relay.account.history(token))
    }
}
