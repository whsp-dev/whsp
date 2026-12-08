package dev.whsp.ui.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.device.DevicePips
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.devices.placesTaken
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.notifications_card_full
import dev.whsp.ui.resources.notifications_card_full_any
import dev.whsp.ui.resources.notifications_card_label
import dev.whsp.ui.resources.notifications_not_now
import dev.whsp.ui.resources.notifications_open_devices
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The notifications card when the account has no room for this device (design/devices.html, P7), in place of asking: the server
 * refused it (`device_limit`), so the system isn't asked for a permission that would do nothing. Its pips and count show the
 * [full] places, it says replacing one turns notifications on here, and Open devices leads there; "Not now" hides it.
 */
@Composable
internal fun NoRoomCard(full: DevicesFull, onOpenDevices: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    val max = full.max
    Card(
        label = stringResource(Res.string.notifications_card_label),
        modifier = modifier,
        warning = true,
        meta = max?.let { placesTaken(it, it) },
        metaLead = max?.let { { DevicePips(it, it) } },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
            Text(
                if (max ==
                    null
                ) {
                    stringResource(Res.string.notifications_card_full_any)
                } else {
                    pluralStringResource(Res.plurals.notifications_card_full, max, max)
                },
                style = WhspTheme.type.sentence,
                color = WhspTheme.colors.fgMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
                Button(stringResource(Res.string.notifications_open_devices), onClick = onOpenDevices, size = ButtonSize.Sm, icon = Lucide.MonitorSmartphone)
                Button(stringResource(Res.string.notifications_not_now), onClick = onNotNow, variant = ButtonVariant.Ghost, size = ButtonSize.Sm)
            }
        }
    }
}
