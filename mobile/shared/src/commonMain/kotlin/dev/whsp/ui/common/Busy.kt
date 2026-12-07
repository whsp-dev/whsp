package dev.whsp.ui.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * How long a busy state ("Saving…", a spinner in a button) shows at least, once shown, as on the web (`web/src/lib/app/busy.ts`).
 * Most answers take a few milliseconds, so without it the state flashes past too fast to read and looks like a glitch rather than
 * a step. One value for the whole app (design/LANGUAGE.md, States: Busy, the rules).
 */
const val MIN_BUSY_MS = 700L

/**
 * Runs [work] and returns or throws as it does, but never sooner than [minMs] after it started, as measured by [timeSource]: hold
 * the busy state around this, and it shows for at least that long. Cancellation passes through at once.
 */
suspend fun <T> atLeast(minMs: Long = MIN_BUSY_MS, timeSource: TimeSource = TimeSource.Monotonic, work: suspend () -> T): T {
    val started = timeSource.markNow()
    val result =
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (
            // A failure waits out the minimum too, then goes on as it came: the busy state said it was being tried.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            delay(minMs.milliseconds - started.elapsedNow())
            throw e
        }
    delay(minMs.milliseconds - started.elapsedNow())
    return result
}
