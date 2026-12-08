package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.device.DeviceMeter
import dev.whsp.ui.components.device.DevicePips
import dev.whsp.ui.components.device.DeviceRow
import dev.whsp.ui.components.device.FreePlaceRow
import dev.whsp.ui.components.device.SuggestionCard
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.devices_free_place
import dev.whsp.ui.resources.devices_label
import dev.whsp.ui.resources.devices_names_sealed
import dev.whsp.ui.resources.devices_remove
import dev.whsp.ui.resources.devices_suggestion
import dev.whsp.ui.resources.devices_this_device
import dev.whsp.ui.resources.sample_browser_active
import dev.whsp.ui.resources.sample_browser_kind
import dev.whsp.ui.resources.sample_browser_name
import dev.whsp.ui.resources.sample_device_active
import dev.whsp.ui.resources.sample_device_kind
import dev.whsp.ui.resources.sample_device_name
import dev.whsp.ui.resources.sample_idle_active
import dev.whsp.ui.resources.sample_idle_kind
import dev.whsp.ui.resources.sample_idle_name
import dev.whsp.ui.resources.sample_meter_count
import dev.whsp.ui.resources.sample_meter_full_count
import dev.whsp.ui.resources.sample_meter_full_state
import dev.whsp.ui.resources.sample_meter_state
import dev.whsp.ui.resources.sample_replace
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** The device list's pieces (design/devices.html): pips, the meter, a device's row in its three looks, a free place, the suggestion. */
@Composable
internal fun DevicesParts() {
    val browser = stringResource(Res.string.sample_browser_name)
    val idle = stringResource(Res.string.sample_idle_name)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        DevicePips(taken = 2, max = 3)
        DevicePips(taken = 3, max = 3)
        Card(label = stringResource(Res.string.devices_label), meta = stringResource(Res.string.devices_names_sealed), padded = false) {
            DeviceMeter(taken = 2, max = 3, count = stringResource(Res.string.sample_meter_count), state = stringResource(Res.string.sample_meter_state))
            DeviceRow(
                name = stringResource(Res.string.sample_device_name),
                kind = stringResource(Res.string.sample_device_kind),
                activity = stringResource(Res.string.sample_device_active),
                browser = false,
                thisDevice = stringResource(Res.string.devices_this_device),
                divider = true,
            )
            DeviceRow(
                name = browser,
                kind = stringResource(Res.string.sample_browser_kind),
                activity = stringResource(Res.string.sample_browser_active),
                browser = true,
                divider = true,
                removeLabel = stringResource(Res.string.devices_remove, browser),
                onRemove = {},
            )
            FreePlaceRow(stringResource(Res.string.devices_free_place))
        }
        DeviceMeter(taken = 3, max = 3, count = stringResource(Res.string.sample_meter_full_count), state = stringResource(Res.string.sample_meter_full_state))
        SuggestionCard(label = stringResource(Res.string.devices_suggestion), replace = stringResource(Res.string.sample_replace), onReplace = {}) {
            DeviceRow(
                name = idle,
                kind = stringResource(Res.string.sample_idle_kind),
                activity = stringResource(Res.string.sample_idle_active),
                browser = false,
                idle = true,
            )
        }
    }
}
