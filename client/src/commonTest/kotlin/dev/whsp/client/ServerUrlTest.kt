package dev.whsp.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ServerUrlTest {
    @Test
    fun `a server url loses its trailing slash and gives its websocket scheme`() {
        val server = ServerUrl.parse(" https://relay.example.com/ ")
        assertEquals("https://relay.example.com", server.http)
        assertEquals("wss://relay.example.com", server.ws)
        assertEquals("ws://192.168.1.20:8080", ServerUrl.parse("http://192.168.1.20:8080").ws)
    }

    @Test
    fun `anything but an http or https url with a host is refused`() {
        for (raw in listOf("relay.example.com", "ftp://relay.example.com", "https://", "")) {
            assertNull(ServerUrl.parseOrNull(raw), raw)
            assertFailsWith<IllegalArgumentException>(raw) { ServerUrl.parse(raw) }
        }
    }
}
