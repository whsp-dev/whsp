package dev.whsp.server

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How many requests one client address may make to a group of routes in each window (docs/PROTOCOL.md §6). */
enum class RateLimit(val requests: Int, val windowMs: Long) {
    LOGIN(10, 60_000L),
    RECOVERY(10, 10 * 60_000L),
    PAIRING_START(10, 60_000L),
    PUBLISH(120, 60_000L),
    DEVICES(30, 60_000L),

    /** Stripe's webhook: Stripe sends a few events per payment, and retries; anything else gets `401 invalid_signature` anyway. */
    WEBHOOK(1_200, 60_000L),
}

/**
 * Fixed-window counters per (limit, client address), in memory and timed by [clock]. At most [maxEntries] windows are kept: when
 * full, ended windows go first and then the oldest, so a flood of addresses costs memory once and no more.
 */
class RateLimiter(private val clock: Clock = Clock.System, private val maxEntries: Int = MAX_ENTRIES) {
    private class Window(val startMs: Long, val endMs: Long, var count: Int)

    private val mutex = Mutex()
    private val windows = LinkedHashMap<String, Window>()

    /** Counts one request from [client], or throws `429 rate_limited` with `Retry-After` once its window is full. */
    suspend fun check(limit: RateLimit, client: String) {
        mutex.withLock {
            val now = clock.nowMs()
            val key = "${limit.name} $client"
            val window = windows[key]?.takeIf { now < it.endMs } ?: Window(now, now + limit.windowMs, 0).also {
                windows.remove(key)
                makeRoom(now)
                windows[key] = it
            }
            if (window.count >= limit.requests) {
                val seconds = (window.endMs - now + MS_PER_SECOND - 1) / MS_PER_SECOND
                throw ApiException(
                    HttpStatusCode.TooManyRequests,
                    "rate_limited",
                    "Too many requests, try again in $seconds s",
                    headers = mapOf(HttpHeaders.RetryAfter to seconds.toString()),
                )
            }
            window.count++
        }
    }

    /** Drops ended windows (the reaper calls this). */
    suspend fun reap() {
        mutex.withLock { windows.values.removeAll { clock.nowMs() >= it.endMs } }
    }

    internal suspend fun size(): Int = mutex.withLock { windows.size }

    private fun makeRoom(now: Long) {
        if (windows.size < maxEntries) return
        windows.values.removeAll { now >= it.endMs }
        val iterator = windows.values.iterator()
        while (windows.size >= maxEntries && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
        }
    }

    private companion object {
        const val MAX_ENTRIES = 10_000
        const val MS_PER_SECOND = 1000L
    }
}

/**
 * The proxies whose `Forwarded` / `X-Forwarded-For` headers are believed (`WHSP_TRUSTED_PROXIES`): addresses, or IPv4 ranges as
 * CIDR (`10.0.0.0/8`). With none, every request is from the address that connected.
 */
class TrustedProxies(entries: List<String>) {
    private val exact = entries.filter { '/' !in it }.toSet()
    private val ranges = entries.filter { '/' in it }.map { entry ->
        val bits = entry.substringAfter('/').toIntOrNull()
        val base = ipv4(entry.substringBefore('/'))
        require(base != null && bits != null && bits in 0..IPV4_BITS) { "WHSP_TRUSTED_PROXIES: $entry is not an IPv4 range like 10.0.0.0/8" }
        val mask = if (bits == 0) 0L else (IPV4_MASK shl (IPV4_BITS - bits)) and IPV4_MASK
        (base and mask) to mask
    }

    operator fun contains(address: String): Boolean {
        if (address in exact) return true
        val ip = ipv4(address) ?: return false
        return ranges.any { (base, mask) -> ip and mask == base }
    }

    /**
     * The client behind [peer]: the peer itself unless it's a trusted proxy; then, reading the forwarded chain from the right, the
     * first address that isn't a trusted proxy (an address further left was written by whoever sent the request, so can't be
     * believed). `Forwarded` wins over `X-Forwarded-For` when both came.
     */
    fun clientOf(peer: String, forwarded: List<String>, forwardedFor: List<String>): String {
        if (peer !in this) return peer
        val chain = forwarded.flatMap(::forwardedFor).ifEmpty { forwardedFor.flatMap { it.split(',') }.map(::bare) }.filter { it.isNotEmpty() }
        return chain.lastOrNull { it !in this } ?: chain.firstOrNull() ?: peer
    }

    companion object {
        private const val IPV4_BITS = 32
        private const val IPV4_MASK = 0xFFFF_FFFFL
        private const val OCTET_MAX = 255

        /** The `for=` addresses of a `Forwarded` header (RFC 7239), quotes, brackets and ports taken off. */
        private fun forwardedFor(header: String): List<String> = header.split(',').mapNotNull { element ->
            element.split(';').map { it.trim() }.firstOrNull { it.startsWith("for=", ignoreCase = true) }?.substring(4)?.let(::bare)
        }

        /** An address without quotes, IPv6 brackets or a port: `"[2001:db8::1]:4711"` → `2001:db8::1`, `192.0.2.1:80` → `192.0.2.1`. */
        private fun bare(raw: String): String {
            val value = raw.trim().removeSurrounding("\"")
            return when {
                value.startsWith("[") -> value.substringAfter('[').substringBefore(']')
                value.count { it == ':' } == 1 -> value.substringBefore(':')
                else -> value
            }
        }

        private fun ipv4(text: String): Long? {
            val parts = text.split('.')
            if (parts.size != 4) return null
            return parts.fold(0L) { acc, part ->
                val octet = part.toIntOrNull()?.takeIf { it in 0..OCTET_MAX && part.length <= 3 } ?: return null
                (acc shl 8) or octet.toLong()
            }
        }

        /** Checks a `WHSP_TRUSTED_PROXIES` entry: an IPv4 or IPv6 address, or an IPv4 range. */
        fun isValidEntry(entry: String): Boolean = when {
            '/' in entry -> runCatching { TrustedProxies(listOf(entry)) }.isSuccess
            ':' in entry -> entry.all { it.isLetterOrDigit() || it == ':' || it == '.' }
            else -> ipv4(entry) != null
        }
    }
}

/** Rate limits by the client's real address, as [TrustedProxies] works it out. */
class RateLimits(val limiter: RateLimiter, private val proxies: TrustedProxies) {
    suspend fun check(call: ApplicationCall, limit: RateLimit) {
        val headers = call.request.headers
        val client = proxies.clientOf(call.request.local.remoteAddress, headers.getAll("Forwarded").orEmpty(), headers.getAll("X-Forwarded-For").orEmpty())
        limiter.check(limit, client)
    }
}
