package dev.whsp.cli

import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class MessagesTest {
    private val relayed = RelayMessage(id = "m1", topicId = "topic", ciphertext = "x", createdAtMs = 1000)

    private fun lines(payload: NotificationPayload) = OpenedMessage.of(relayed, payload).toPlainLines { "at $it" }

    @Test
    fun `a plain message is one line with its time and body`() {
        assertEquals(listOf("at 1000  Backup complete"), lines(NotificationPayload(body = "Backup complete")))
    }

    @Test
    fun `the header carries a priority other than the default the title and the tags`() {
        val payload = NotificationPayload(title = "Deploy", body = "v1.0 is live", priority = 5, tags = listOf("ci", "prod"))
        assertEquals(listOf("at 1000  [max] Deploy: v1.0 is live #ci #prod"), lines(payload))
    }

    @Test
    fun `further body lines the link and the actions are indented below`() {
        val payload = NotificationPayload(
            body = "first\nsecond",
            clickUrl = "https://ci.example.com/1",
            actions = listOf(NotificationAction("Logs", "https://ci.example.com/1/logs")),
        )
        assertEquals(
            listOf("at 1000  first", "  second", "  link: https://ci.example.com/1", "  [Logs] https://ci.example.com/1/logs"),
            lines(payload),
        )
    }

    @Test
    fun `when the relay removes it closes the lines and json carries it`() {
        val opened = OpenedMessage.of(relayed.copy(expiresAtMs = 5000), NotificationPayload(body = "first\nsecond"))
        assertEquals(listOf("at 1000  first", "  second", "  expires: at 5000"), opened.toPlainLines { "at $it" })
        assertEquals("5000", Json.parseToJsonElement(opened.toJsonLine()).jsonObject.getValue("expires_at_ms").jsonPrimitive.content)
    }

    @Test
    fun `control characters cannot reach the terminal`() {
        val payload = NotificationPayload(title = "\u001b[2J", body = "a\u0007b\tc")
        assertEquals(listOf("at 1000  �[2J: a�b\tc"), lines(payload))
    }

    @Test
    fun `a json line holds the envelope and every payload field`() {
        val payload = NotificationPayload(title = "T", body = "B", priority = 4, tags = listOf("x"), sentAtMs = 900)
        val json = Json.parseToJsonElement(OpenedMessage.of(relayed, payload).toJsonLine()).jsonObject
        assertEquals(
            setOf("id", "topic_id", "created_at_ms", "title", "body", "priority", "tags", "click_url", "actions", "sent_at_ms"),
            json.keys,
        )
        assertEquals("m1", json.getValue("id").jsonPrimitive.content)
        assertEquals("B", json.getValue("body").jsonPrimitive.content)
        assertEquals("900", json.getValue("sent_at_ms").jsonPrimitive.content)
    }

    @Test
    fun `a message from one of several topics names it and json carries it`() {
        val opened = OpenedMessage.of(relayed, NotificationPayload(body = "hi"), topic = "alerts")
        assertEquals(listOf("at 1000  alerts | hi"), opened.toPlainLines(labelled = true) { "at $it" })
        assertEquals(listOf("at 1000  hi"), opened.toPlainLines { "at $it" })
        assertEquals("alerts", Json.parseToJsonElement(opened.toJsonLine()).jsonObject.getValue("topic").jsonPrimitive.content)
    }

    @Test
    fun `priorities read by number or name`() {
        assertEquals(listOf(1, 2, 3, 4, 5, 5), listOf("1", "low", "default", "HIGH", "max", "urgent").map(Priority::parse))
        assertEquals("high", Priority.nameOf(4))
    }
}
