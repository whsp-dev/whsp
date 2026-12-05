package dev.whsp.ui.common

/** The day [ms] falls on in the phone's time zone, counted from 1970-01-01: to group a list by day. */
expect fun localDay(ms: Long): Long

/** The time of day, as the phone's locale writes it (`14:05`, `2:05 PM`). */
expect fun formatTime(ms: Long): String

/** The day and the month, as the phone's locale writes it (`6 Dec`, `Dec 6`). */
expect fun formatDay(ms: Long): String

/** The date and the time in full, for one message on its own. */
expect fun formatDateTime(ms: Long): String
