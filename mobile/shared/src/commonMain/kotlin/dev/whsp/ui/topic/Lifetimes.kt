package dev.whsp.ui.topic

import androidx.compose.runtime.Composable
import dev.whsp.core.WhspProtocol
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.send_lifetime_days
import dev.whsp.ui.resources.send_lifetime_hours
import org.jetbrains.compose.resources.pluralStringResource

// How long the relay keeps a test, as the web's send form offers it (web/src/lib/app/compose.ts) and `whsp pub --ttl` takes it:
// from an hour to a week.
private const val HOUR = 3_600
private const val DAY = 86_400
private val LIFETIMES = listOf(HOUR, 12 * HOUR, DAY, WhspProtocol.DEFAULT_TTL_SECONDS, WhspProtocol.MAX_TTL_SECONDS)

/**
 * The lifetimes, in seconds, for an account whose messages are kept [maxSeconds] at most: those up to it, and its longest itself
 * when that isn't one of them (14 days).
 */
fun lifetimesUpTo(maxSeconds: Int): List<Int> {
    val within = LIFETIMES.filter { it <= maxSeconds }
    return if (maxSeconds in within) within else within + maxSeconds
}

/** What's picked first: three days, or the longest the account has when that's less (a day on whsp.dev's free plan). */
fun defaultLifetime(maxSeconds: Int): Int = minOf(WhspProtocol.DEFAULT_TTL_SECONDS, maxSeconds)

/** A lifetime's name: whole days in days, anything else in hours. */
@Composable
fun lifetimeName(seconds: Int): String = if (seconds % DAY == 0) {
    pluralStringResource(Res.plurals.send_lifetime_days, seconds / DAY, seconds / DAY)
} else {
    pluralStringResource(Res.plurals.send_lifetime_hours, seconds / HOUR, seconds / HOUR)
}
