package dev.whsp.server

import co.touchlab.kermit.Logger
import dev.whsp.core.RelayMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * What a wake-up asks of the push service (docs/MOBILE.md, decisions 2 and 3): [priority] is the highest of its burst's messages
 * (1 to 5), [high] from 3 up, which may wake a phone in Doze, and [ttlSeconds] is how long it's worth delivering. An Android
 * phone's carries no message: it fetches what's new itself. A browser's and an iPhone's carry how many messages the burst held
 * ([count]) and the newest of them ([newest]), still sealed to its topic.
 */
data class WakeUp(val priority: Int, val ttlSeconds: Long, val count: Int = 1, val newest: RelayMessage? = null) {
    val high: Boolean get() = priority >= PushDispatcher.HIGH_PRIORITY
}

/** How one wake-up went. */
sealed interface PushResult {
    data object Sent : PushResult

    /** The push service no longer knows the token (the app was uninstalled, the token replaced or never valid): forget the device. */
    data object Gone : PushResult

    /** Try again later: the push service is busy or failing, or couldn't be reached. [afterMs] is its `Retry-After`, when it sent one. */
    data class Retry(val afterMs: Long? = null) : PushResult

    /** Refused for a reason no retry fixes, and not the token's fault: the device stays. [reason] names no token or key. */
    data class Failed(val reason: String) : PushResult
}

/** Sends one wake-up to one device. The real ones are [FcmSender], [ApnsSender] and [WebPushSender], through [PushSenders]. */
fun interface PushSender {
    suspend fun send(target: PushTarget, wakeUp: WakeUp): PushResult

    /** Whether this sends to the devices of [platform]: a device no sender takes gets no wake-up (an Android phone without FCM). */
    fun sends(platform: String): Boolean = true
}

/** Each platform's sender: [byPlatform] maps `android`, `ios` and `web` to theirs, and a platform it lacks gets nothing. */
class PushSenders(private val byPlatform: Map<String, PushSender>) : PushSender {
    override suspend fun send(target: PushTarget, wakeUp: WakeUp): PushResult =
        byPlatform[target.platform]?.send(target, wakeUp) ?: PushResult.Failed("no sender for ${target.platform}")

    override fun sends(platform: String): Boolean = platform in byPlatform
}

/** One message stored, as the fan-out needs it: whose, the message itself, and until when it's worth a wake-up. */
class Published(val accountId: String, val message: RelayMessage, val expiresAtMs: Long)

/**
 * How long the fan-out waits to gather a burst ([coalesceMs]), and how it retries a busy or failing push service: at most [attempts]
 * tries, waiting [retryBaseMs] doubled each time (or the service's `Retry-After`, if longer), never more than [retryMaxMs].
 */
data class PushTiming(
    val coalesceMs: Long = 1_000L,
    val attempts: Int = DEFAULT_ATTEMPTS,
    val retryBaseMs: Long = 1_000L,
    val retryMaxMs: Long = DEFAULT_RETRY_MAX_MS,
) {
    companion object {
        const val DEFAULT_ATTEMPTS = 5
        const val DEFAULT_RETRY_MAX_MS = 10 * 60_000L
    }
}

/**
 * The fan-out of wake-ups (docs/PROTOCOL.md §4, Push). Publishing a message only drops it in a queue ([notify]): publish never waits on
 * the push service, and a slow or failing one never fails it. The queue is drained in the background ([start]): the first message for
 * an account opens a window of [PushTiming.coalesceMs], every message for that account in it joins, and then each of the account's
 * devices gets one wake-up, unless it muted every topic the burst touched. Its priority is the highest of those messages' (high
 * from 3 up), and it lives as long as the longest of them, at most FCM's 28 days; a browser's and an iPhone's also carry how many
 * messages it wanted and the newest of them. A device no sender takes ([PushSender.sends]) gets none. A token the push service says is gone
 * deletes its device. Logs carry counts and exception classes only.
 */
@OptIn(ExperimentalAtomicApi::class)
class PushDispatcher(
    private val devices: DeviceStore,
    private val sender: PushSender,
    private val clock: Clock = Clock.System,
    private val timing: PushTiming = PushTiming(),
) {
    private val log = Logger.withTag("push")
    private val queue = Channel<Published>(QUEUE_CAPACITY)
    private val mutex = Mutex()
    private val pending = HashMap<String, Burst>()

    /** Messages queued or in a burst whose wake-ups haven't all gone (or been given up on). */
    private val busy = AtomicInt(0)

    /** One topic's share of a burst: its highest priority, latest expiry, how many messages, and the newest ([order] in the burst). */
    private class TopicBurst(val priority: Int, val expiresAtMs: Long, val count: Int, val newest: RelayMessage, val order: Int)

    /** One account's messages gathered in one window, by topic. */
    private class Burst {
        val topics = HashMap<String, TopicBurst>()
        var messages = 0

        fun add(published: Published) {
            val message = published.message
            val before = topics[message.topicId]
            topics[message.topicId] = TopicBurst(
                priority = maxOf(before?.priority ?: 0, message.priority),
                expiresAtMs = maxOf(before?.expiresAtMs ?: 0L, published.expiresAtMs),
                count = (before?.count ?: 0) + 1,
                newest = message,
                order = messages,
            )
            messages++
        }
    }

    /** Queues the wake-ups for [published]. Never waits and never throws: a full queue drops it, with a log line. */
    fun notify(published: Published) {
        busy.incrementAndFetch()
        if (!queue.trySend(published).isSuccess) {
            busy.decrementAndFetch()
            log.w { "queue full: dropped a wake-up for account ${published.accountId}" }
        }
    }

    /** Drains the queue in [scope] until it's cancelled. */
    fun start(scope: CoroutineScope): Job = scope.launch {
        for (published in queue) {
            val opensBurst = mutex.withLock {
                val burst = pending[published.accountId]
                (burst ?: Burst().also { pending[published.accountId] = it }).add(published)
                burst == null
            }
            if (opensBurst) launch { fanOutAfterWindow(published.accountId) }
        }
    }

    /** Waits until every queued message's wake-ups have gone, or [timeoutMs] passes (tests). */
    suspend fun awaitIdle(timeoutMs: Long = IDLE_TIMEOUT_MS) {
        withTimeout(timeoutMs) {
            while (busy.load() > 0) delay(IDLE_POLL_MS)
        }
    }

    private suspend fun fanOutAfterWindow(accountId: String) {
        delay(timing.coalesceMs)
        val burst = mutex.withLock { pending.remove(accountId) } ?: return
        try {
            fanOut(accountId, burst)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // A database that can't be read (locked, full) loses this burst's wake-ups, not the dispatcher: the next burst tries again.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.w { "fan-out for account $accountId failed: ${e::class.simpleName}" }
        } finally {
            repeat(burst.messages) { busy.decrementAndFetch() }
        }
    }

    private suspend fun fanOut(accountId: String, burst: Burst) = coroutineScope {
        for (target in devices.targets(accountId).filter { sender.sends(it.platform) }) {
            val wanted = burst.topics.filterKeys { it !in target.mutedTopicIds }.values
            if (wanted.isEmpty()) continue
            val priority = wanted.maxOf { it.priority }
            val expiresAtMs = wanted.maxOf { it.expiresAtMs }
            val newest = wanted.maxBy { it.order }.newest
            launch { deliver(target, priority, expiresAtMs, wanted.sumOf { it.count }, newest) }
        }
    }

    /** Sends one device its wake-up, retrying a busy or failing push service until it goes, is refused, or isn't worth sending. */
    private suspend fun deliver(target: PushTarget, priority: Int, expiresAtMs: Long, count: Int, newest: RelayMessage) {
        var attempt = 0
        while (true) {
            val ttlSeconds = ((expiresAtMs - clock.nowMs()) / MS_PER_SECOND).coerceAtMost(FCM_MAX_TTL_SECONDS)
            if (ttlSeconds <= 0) return
            val retry = handle(target.pushToken, sendOnce(target, WakeUp(priority, ttlSeconds, count, newest))) ?: return
            attempt++
            if (attempt >= timing.attempts) {
                log.w { "wake-up given up after $attempt tries" }
                return
            }
            val backoff = (timing.retryBaseMs shl (attempt - 1).coerceAtMost(MAX_SHIFT)).coerceAtMost(timing.retryMaxMs)
            delay(maxOf(backoff, retry.afterMs ?: 0L).coerceAtMost(timing.retryMaxMs))
        }
    }

    private suspend fun sendOnce(target: PushTarget, wakeUp: WakeUp): PushResult = try {
        sender.send(target, wakeUp)
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Unreachable, timed out, or no access token: each engine and the token exchange throw their own types; all are worth a retry.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        log.w { "wake-up failed: ${e::class.simpleName}" }
        PushResult.Retry()
    }

    /** Acts on [result]: the retry it asks for, or null when this device's wake-up is done with. */
    private fun handle(pushToken: String, result: PushResult): PushResult.Retry? {
        when (result) {
            PushResult.Sent -> Unit
            PushResult.Gone -> {
                devices.forget(pushToken)
                log.i { "deleted a device whose push token is gone" }
            }
            is PushResult.Failed -> log.w { "wake-up refused: ${result.reason}" }
            is PushResult.Retry -> return result
        }
        return null
    }

    companion object {
        /** Messages of this priority and above may wake a phone in Doze (docs/MOBILE.md, decision 3). */
        const val HIGH_PRIORITY = 3

        /** FCM keeps a message at most 28 days. */
        const val FCM_MAX_TTL_SECONDS = 28L * 24 * 60 * 60

        private const val QUEUE_CAPACITY = 10_000
        private const val MS_PER_SECOND = 1000L
        private const val MAX_SHIFT = 20
        private const val IDLE_TIMEOUT_MS = 5_000L
        private const val IDLE_POLL_MS = 5L
    }
}
