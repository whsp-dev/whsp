package dev.whsp.data

import kotlin.test.Test
import kotlin.test.assertEquals

class MessageChannelTest {
    @Test
    fun `each priority has its own channel and anything outside the range is clamped`() {
        assertEquals(
            listOf(MessageChannel.Min, MessageChannel.Min, MessageChannel.Low, MessageChannel.Default, MessageChannel.High, MessageChannel.Max),
            listOf(0, 1, 2, 3, 4, 5).map(MessageChannel::of),
        )
        assertEquals(MessageChannel.Max, MessageChannel.of(9))
    }
}
