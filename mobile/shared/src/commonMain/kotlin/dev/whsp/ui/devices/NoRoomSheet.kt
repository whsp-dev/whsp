package dev.whsp.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.data.DeviceList
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.device.SuggestionCard
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.devices_label
import dev.whsp.ui.resources.devices_no_room_label
import dev.whsp.ui.resources.devices_no_room_text
import dev.whsp.ui.resources.devices_no_room_text_any
import dev.whsp.ui.resources.devices_no_room_text_single
import dev.whsp.ui.resources.devices_no_room_title
import dev.whsp.ui.resources.devices_or_replace_another
import dev.whsp.ui.resources.devices_replace
import dev.whsp.ui.resources.devices_suggestion
import dev.whsp.ui.resources.notifications_not_now
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Turning notifications on with no room (design/devices.html, P5, T3), while [visible]: the device inactive the longest with one tap
 * to replace it, then the others, each replaced by its ×. Replacing signs that one out and registers this device again; the sheet's
 * words are the confirmation, so no dialog follows. Never automatic.
 */
@Composable
fun NoRoomSheet(
    visible: Boolean,
    list: DeviceList?,
    nowMs: Long,
    onReplace: (String) -> Unit,
    onDismiss: () -> Unit,
    replacing: String? = null,
    error: UiMessage? = null,
) {
    BottomSheet(visible = visible, onDismiss = onDismiss, label = stringResource(Res.string.devices_no_room_label)) {
        NoRoom(list, nowMs, replacing, error, onReplace, onDismiss)
    }
}

/** What the sheet holds, apart from it: the screenshots draw this. */
@Composable
internal fun ColumnScope.NoRoom(list: DeviceList?, nowMs: Long, replacing: String?, error: UiMessage?, onReplace: (String) -> Unit, onDismiss: () -> Unit) {
    val max = list?.max
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.oneHalf)) {
        Text(stringResource(Res.string.devices_no_room_title), style = WhspTheme.type.title, color = WhspTheme.colors.fgPrimary)
        Text(
            when (max) {
                null -> stringResource(Res.string.devices_no_room_text_any)
                1 -> stringResource(Res.string.devices_no_room_text_single)
                else -> pluralStringResource(Res.plurals.devices_no_room_text, max, max)
            },
            style = WhspTheme.type.sentence,
            color = WhspTheme.colors.fgMuted,
        )
    }
    FormAlert(error?.text())
    val suggestion = list?.suggestion
    if (suggestion != null) {
        SuggestionCard(
            label = stringResource(Res.string.devices_suggestion),
            replace = stringResource(Res.string.devices_replace, suggestion.title()),
            onReplace = { onReplace(suggestion.id) },
            busy = replacing == suggestion.id,
        ) { DeviceEntry(suggestion, nowMs) }
    }
    val others = list?.devices.orEmpty().filterNot { it.thisDevice || it.id == suggestion?.id }
    if (others.isNotEmpty()) {
        Text(stringResource(Res.string.devices_or_replace_another), style = WhspTheme.type.overline, color = WhspTheme.colors.fgMuted)
        Card(label = stringResource(Res.string.devices_label), active = false, padded = false) {
            others.forEachIndexed { index, device ->
                DeviceEntry(device, nowMs, divider = index > 0, replaces = true, onRemove = { onReplace(device.id) }.takeUnless { replacing != null })
            }
        }
    }
    Button(stringResource(Res.string.notifications_not_now), onClick = onDismiss, variant = ButtonVariant.Secondary, modifier = Modifier.fillMaxWidth())
}
