package dev.whsp.client

import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class TopicFrameTest {
    @Test
    fun `a frame is a relay event by its type`() {
        val message = """{"type":"message","id":"m1","topic_id":"t1","version":1,"ciphertext":"c","created_at_ms":5,"priority":4}"""
        assertEquals(TopicFrame.Event(RelayMessage("m1", "t1", 1, "c", 5, priority = 4)), TopicFrame.of(message))
        assertEquals(TopicFrame.Event(RemovedEvent("m1", "t1")), TopicFrame.of("""{"type":"removed","id":"m1","topic_id":"t1"}"""))
    }

    @Test
    fun `an event of a type this client doesn't know is told apart from a frame that isn't an event`() {
        assertEquals(TopicFrame.UnknownEvent, TopicFrame.of("""{"type":"reaction","id":"m1"}"""))
        for (frame in listOf("not json", """{"id":"m1"}""", """{"type":7}""", "[]")) assertEquals(TopicFrame.Malformed, TopicFrame.of(frame), frame)
    }
}
