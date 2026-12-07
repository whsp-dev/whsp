package dev.whsp.ui.common

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BusyTest {
    private suspend fun <T> TestScope.held(work: suspend () -> T): T = atLeast(timeSource = testScheduler.timeSource, work = work)

    @Test
    fun `a quick answer is held until the minimum has passed`() = runTest {
        assertEquals("saved", held { "saved" })
        assertEquals(MIN_BUSY_MS, currentTime)
    }

    @Test
    fun `a quick failure is held as long and then thrown as it came`() = runTest {
        val failure = IllegalStateException("refused")
        val thrown = assertFailsWith<IllegalStateException> { held { throw failure } }
        assertTrue(thrown === failure)
        assertEquals(MIN_BUSY_MS, currentTime)
    }

    @Test
    fun `slow work is held no longer than it takes`() = runTest {
        held { delay(MIN_BUSY_MS + 300) }
        assertEquals(MIN_BUSY_MS + 300, currentTime)
    }

    @Test
    fun `part of the minimum already spent is not waited again`() = runTest {
        held { delay(500) }
        assertEquals(MIN_BUSY_MS, currentTime)
    }

    @Test
    fun `a zero minimum waits for nothing`() = runTest {
        assertEquals(1, atLeast(minMs = 0, timeSource = testScheduler.timeSource) { 1 })
        assertEquals(0, currentTime)
    }

    @Test
    fun `cancellation passes through at once`() = runTest {
        val never = CompletableDeferred<Unit>()
        val busy = async { held { never.await() } }
        runCurrent()
        busy.cancel()
        assertFailsWith<CancellationException> { busy.await() }
        assertEquals(0, currentTime)
    }
}
