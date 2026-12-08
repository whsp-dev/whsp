package dev.whsp.ui.devices

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.data.Device
import dev.whsp.ui.components.device.DeviceRow
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.devices_remove
import dev.whsp.ui.resources.devices_replace
import dev.whsp.ui.resources.devices_this_device
import org.jetbrains.compose.resources.stringResource

/**
 * [device] as a row of the list at [nowMs], with an × that [onRemove]s it (never on this device's own row), named "Replace" rather
 * than "Remove" where it [replaces] it.
 */
@Composable
internal fun DeviceEntry(
    device: Device,
    nowMs: Long,
    modifier: Modifier = Modifier,
    divider: Boolean = false,
    replaces: Boolean = false,
    onRemove: (() -> Unit)? = null,
) {
    val name = device.title()
    DeviceRow(
        name = name,
        kind = device.kind(),
        activity = device.activity(nowMs),
        browser = device.browser,
        modifier = modifier,
        thisDevice = if (device.thisDevice) stringResource(Res.string.devices_this_device) else null,
        idle = device.idle(nowMs),
        divider = divider,
        removeLabel = stringResource(if (replaces) Res.string.devices_replace else Res.string.devices_remove, name),
        onRemove = onRemove,
    )
}
