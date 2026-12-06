package dev.whsp.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.http.HttpHeaders
import io.ktor.http.fromHttpToGmtDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/**
 * How long a message stays in storage after it's due, unless the server removes it first (docs/PROTOCOL.md §3, Sync). Only while
 * not connected: connected, the server's removal is on its way.
 */
val EXPIRY_GRACE_MS = 24.hours.inWholeMilliseconds

/** HTTP dates go to the second: the server's time was somewhere in that second, so the middle of it is the best guess. */
private const val HALF_SECOND_MS = 500L

/**
 * The server's time as the phone best knows it (docs/PROTOCOL.md §3, Sync, Expiry on the client): the [device]'s clock plus how far
 * it was off the server's `Date` on the last answer ([observe]). Until a first answer, the offset the cache kept ([restore]), else
 * the device's clock alone. Expiry is judged by [now], so a phone whose clock is wrong still hides messages on the server's time.
 */
class ServerClock(private val device: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private val measured = MutableStateFlow<Long?>(null)
    private val restored = MutableStateFlow<Long?>(null)

    /** The offset measured since the app started, to keep with the cache; null before a first answer. */
    val offsetMs: Long? get() = measured.value

    fun now(): Long = device() + (measured.value ?: restored.value ?: 0L)

    /** An answer came with the server's `Date` [header]: the offset is now what it says. One that doesn't parse changes nothing. */
    fun observe(header: String?) {
        val server = header?.let { parse(it) } ?: return
        measured.value = server + HALF_SECOND_MS - device()
    }

    /** The offset the cache kept from an earlier run, used until an answer measures it afresh. */
    fun restore(offsetMs: Long?) {
        restored.value = offsetMs
    }

    private fun parse(header: String): Long? = try {
        header.fromHttpToGmtDate().timestamp
    } catch (
        // Ktor throws a bare IllegalStateException (or worse) on a date it can't read; a garbled header just isn't a measurement.
        @Suppress("TooGenericExceptionCaught") _: Exception,
    ) {
        null
    }
}

/** Every answer [this] client gets tells [clock] the server's time. */
fun HttpClient.reportServerTime(clock: ServerClock): HttpClient = apply {
    plugin(HttpSend).intercept { request ->
        execute(request).also { call -> clock.observe(call.response.headers[HttpHeaders.Date]) }
    }
}
