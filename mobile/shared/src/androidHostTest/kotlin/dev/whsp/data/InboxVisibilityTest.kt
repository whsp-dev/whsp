package dev.whsp.data

import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InboxVisibilityTest {
    private val visibility = InboxVisibility()
    private val list = Any()

    private fun message(topic: String = "topic_a", priority: Int = 3, title: String? = null, body: String = "hello", tags: List<String> = emptyList()) =
        OpenedMessage(
            RelayMessage(id = "msg_1", topicId = topic, priority = priority, ciphertext = "", seq = 1, createdAtMs = 0),
            NotificationPayload(title = title, body = body, priority = priority, tags = tags),
            read = false,
        )

    @Test
    fun `nothing is hidden while no list is on screen`() {
        assertFalse(visibility.showing)
        assertFalse(visibility.hides(message()))
    }

    @Test
    fun `a list of everything hides every message`() {
        visibility.show(list, InboxShown())
        assertTrue(visibility.hides(message("topic_a")))
        assertTrue(visibility.hides(message("topic_b", priority = 1)))
    }

    @Test
    fun `a list filtered by topic and priority hides only what it shows`() {
        visibility.show(list, InboxShown(CacheFilter("topic_a", minPriority = 4)))
        assertTrue(visibility.hides(message("topic_a", priority = 5)))
        assertFalse(visibility.hides(message("topic_a", priority = 3)))
        assertFalse(visibility.hides(message("topic_b", priority = 5)))
    }

    @Test
    fun `a list searching hides only its matches`() {
        visibility.show(list, InboxShown(terms = searchTerms("café #prod")))
        assertTrue(visibility.hides(message(title = "Cafe opened", tags = listOf("prod"))))
        assertFalse(visibility.hides(message(title = "Cafe opened")))
        assertFalse(visibility.hides(message(body = "nothing here", tags = listOf("prod"))))
    }

    @Test
    fun `a list leaving while another arrives keeps the other one`() {
        val next = Any()
        visibility.show(list, InboxShown())
        visibility.show(next, InboxShown())
        visibility.hide(list)
        assertTrue(visibility.hides(message()))
        visibility.hide(next)
        assertFalse(visibility.hides(message()))
    }
}
