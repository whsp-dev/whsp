package dev.whsp.ui.common

import androidx.compose.runtime.Composable

/** The day [ms] falls on in the phone's time zone, counted from 1970-01-01: to group a list by day. */
expect fun localDay(ms: Long): Long

/**
 * The time of day, as the phone's locale writes it (`14:05`, `2:05 PM`), on a 24-hour clock when the phone's settings ask for one
 * whatever the locale (Android's "Use 24-hour format", iOS's "24-Hour Time").
 */
@Composable
expect fun formatTime(ms: Long): String

/** The day and the month, as the phone's locale writes it (`6 Dec`, `Dec 6`). */
expect fun formatDay(ms: Long): String

/** The day, the month and the year, as the phone's locale writes it (`4 Dec 2026`, `Dec 4, 2026`): when a topic was added. */
expect fun formatDate(ms: Long): String

/** The date and the time in full, for one message on its own, with the clock [formatTime] uses. */
@Composable
expect fun formatDateTime(ms: Long): String
