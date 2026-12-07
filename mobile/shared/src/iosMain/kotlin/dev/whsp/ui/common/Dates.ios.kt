package dev.whsp.ui.common

import androidx.compose.runtime.Composable
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone

actual fun localDay(ms: Long): Long {
    val offset = NSTimeZone.localTimeZone.secondsFromGMTForDate(date(ms))
    return (ms / MS_PER_SECOND + offset).floorDiv(SECONDS_PER_DAY)
}

// NSDateFormatter's styles follow the phone's own 24-Hour Time over the locale's habit.
@Composable
actual fun formatTime(ms: Long): String = NSDateFormatter().apply {
    dateStyle = NSDateFormatterNoStyle
    timeStyle = NSDateFormatterShortStyle
}.stringFromDate(date(ms))

actual fun formatDay(ms: Long): String = NSDateFormatter().apply { setLocalizedDateFormatFromTemplate(DAY_SKELETON) }.stringFromDate(date(ms))

actual fun formatDate(ms: Long): String = NSDateFormatter().apply { setLocalizedDateFormatFromTemplate(DATE_YEAR_SKELETON) }.stringFromDate(date(ms))

@Composable
actual fun formatDateTime(ms: Long): String = NSDateFormatter().apply {
    dateStyle = NSDateFormatterMediumStyle
    timeStyle = NSDateFormatterShortStyle
}.stringFromDate(date(ms))

private fun date(ms: Long): NSDate = NSDate.dateWithTimeIntervalSince1970(ms / MS_PER_SECOND.toDouble())

private const val DAY_SKELETON = "dMMM"
private const val DATE_YEAR_SKELETON = "yMMMd"
private const val MS_PER_SECOND = 1000L
private const val SECONDS_PER_DAY = 86_400L
