package dev.whsp.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.toHttpDate
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerClockTest {
    private var deviceMs = SENT_MS
    private val clock = ServerClock { deviceMs }

    @Test
    fun `the device's clock is used until an answer or the cache says otherwise`() {
        assertEquals(SENT_MS, clock.now())
        assertNull(clock.offsetMs)
        clock.restore(-HOUR_MS)
        assertEquals(SENT_MS - HOUR_MS, clock.now())
        // What was kept is used, but only a measurement is kept again.
        assertNull(clock.offsetMs)
    }

    @Test
    fun `an answer's date sets the offset and outranks the one kept`() {
        clock.restore(-HOUR_MS)
        deviceMs = SENT_MS - 2 * HOUR_MS
        clock.observe(GMTDate(SENT_MS).toHttpDate())
        // To the second, so the middle of it.
        assertEquals(2 * HOUR_MS + 500, clock.offsetMs)
        assertEquals(SENT_MS + 500, clock.now())
        deviceMs += 1_000
        assertEquals(SENT_MS + 1_500, clock.now())
    }

    @Test
    fun `a missing or garbled date changes nothing`() {
        clock.observe(null)
        clock.observe("yesterday-ish")
        assertNull(clock.offsetMs)
        assertEquals(SENT_MS, clock.now())
    }

    @Test
    fun `every answer the app's client gets tells the clock the server's time`() = runTest {
        val engine = MockEngine { respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.Date, GMTDate(SENT_MS + HOUR_MS).toHttpDate())) }
        HttpClient(engine).reportServerTime(clock).use { it.get("http://whsp.test/v1/config") }
        assertEquals(HOUR_MS + 500, clock.offsetMs)
    }
}
