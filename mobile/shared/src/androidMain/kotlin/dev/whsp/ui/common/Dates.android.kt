package dev.whsp.ui.common

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

actual fun localDay(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

@Composable
actual fun formatTime(ms: Long): String = formatTime(ms, rememberHour24())

actual fun formatDay(ms: Long): String = format(ms, DAY_SKELETON)

actual fun formatDate(ms: Long): String = format(ms, DATE_SKELETON)

@Composable
actual fun formatDateTime(ms: Long): String = formatDateTime(ms, rememberHour24())

/** The time of day in [locale], on a 24-hour clock or not as [hour24] says, whatever the locale's own habit. */
internal fun formatTime(ms: Long, hour24: Boolean, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String =
    format(ms, hourSkeleton(hour24), locale, zone)

/** The date and the time in [locale], on a 24-hour clock or not as [hour24] says. */
internal fun formatDateTime(ms: Long, hour24: Boolean, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String =
    format(ms, DATE_SKELETON + hourSkeleton(hour24), locale, zone)

/**
 * Whether the phone shows a 24-hour clock: Android's "Use 24-hour format", which, left on its default, follows the locale. The
 * locale alone would give an en-US phone set to 24 hours "2:05 PM".
 */
@Composable
private fun rememberHour24(): Boolean {
    val context = LocalContext.current
    return remember(context) { DateFormat.is24HourFormat(context) }
}

private fun hourSkeleton(hour24: Boolean) = if (hour24) HOUR_24_SKELETON else HOUR_12_SKELETON

/** [ms] in the pattern [locale] uses for the fields of [skeleton], in its order and with its separators. */
private fun format(ms: Long, skeleton: String, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))

/** A day of the month and the month's short name, in whatever order the locale puts them. */
private const val DAY_SKELETON = "dMMM"

/** The year, the month's short name and the day: the medium date (`6 Dec 2026`, `Dec 6, 2026`). */
private const val DATE_SKELETON = "yMMMd"

/** Hours from 0 to 23 and minutes. */
private const val HOUR_24_SKELETON = "Hm"

/** Hours from 1 to 12, minutes and the day period. */
private const val HOUR_12_SKELETON = "hm"
