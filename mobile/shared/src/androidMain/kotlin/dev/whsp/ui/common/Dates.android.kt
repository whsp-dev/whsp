package dev.whsp.ui.common

import android.text.format.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

actual fun localDay(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

actual fun formatTime(ms: Long): String = local(ms).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()))

actual fun formatDay(ms: Long): String {
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), DAY_SKELETON)
    return local(ms).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

actual fun formatDateTime(ms: Long): String =
    local(ms).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.getDefault()))

private fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())

/** A day of the month and the month's short name, in whatever order the locale puts them. */
private const val DAY_SKELETON = "dMMM"
