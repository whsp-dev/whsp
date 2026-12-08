package dev.whsp.ui.devices

import androidx.compose.runtime.Composable
import dev.whsp.data.Device
import dev.whsp.ui.common.formatDate
import dev.whsp.ui.common.formatDay
import dev.whsp.ui.common.localDay
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.devices_active_days
import dev.whsp.ui.resources.devices_active_today
import dev.whsp.ui.resources.devices_active_yesterday
import dev.whsp.ui.resources.devices_browser_added
import dev.whsp.ui.resources.devices_count
import dev.whsp.ui.resources.devices_device_added
import dev.whsp.ui.resources.devices_inactive
import dev.whsp.ui.resources.devices_unlimited
import dev.whsp.ui.resources.devices_unnamed
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A device inactive this long reads idle (design/devices.html): both clients register at least once a day while in use. */
internal const val IDLE_DAYS = 14
private const val DAY_MS = 86_400_000L

/** How many places are taken of how many: "2 of 3", or "5 of ∞" when the server sets no limit. */
@Composable
internal fun placesTaken(taken: Int, max: Int?): String =
    stringResource(Res.string.devices_count, taken.toString(), max?.toString() ?: stringResource(Res.string.devices_unlimited))

/** The device's name as opened here, or "Unnamed device". */
@Composable
internal fun Device.title(): String = name ?: stringResource(Res.string.devices_unnamed)

/** What it is and the day it was added: "device · added 2 Nov 2026". */
@Composable
internal fun Device.kind(): String = stringResource(if (browser) Res.string.devices_browser_added else Res.string.devices_device_added, formatDate(createdAtMs))

/** Whether it has been inactive long enough to read idle, at [nowMs]. */
internal fun Device.idle(nowMs: Long): Boolean = (nowMs - registeredAtMs) / DAY_MS >= IDLE_DAYS

/** When it was last active ("active today", "active 3 days ago"), or how long it hasn't been and when the server deletes it. */
@Composable
internal fun Device.activity(nowMs: Long): String {
    if (idle(nowMs)) {
        val days = ((nowMs - registeredAtMs) / DAY_MS).toInt()
        return pluralStringResource(Res.plurals.devices_inactive, days, days, formatDay(expiresAtMs))
    }
    return when (val days = (localDay(nowMs) - localDay(registeredAtMs)).toInt()) {
        in Int.MIN_VALUE..0 -> stringResource(Res.string.devices_active_today)
        1 -> stringResource(Res.string.devices_active_yesterday)
        else -> pluralStringResource(Res.plurals.devices_active_days, days, days)
    }
}
