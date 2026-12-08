package dev.whsp.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import dev.whsp.data.DeviceList
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.device.DeviceMeter
import dev.whsp.ui.components.device.FreePlaceRow
import dev.whsp.ui.components.device.SuggestionCard
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.overlay.Dialog
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.Footnote
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.devices_free_place
import dev.whsp.ui.resources.devices_full
import dev.whsp.ui.resources.devices_keep
import dev.whsp.ui.resources.devices_label
import dev.whsp.ui.resources.devices_limit_note
import dev.whsp.ui.resources.devices_limit_note_none
import dev.whsp.ui.resources.devices_meter
import dev.whsp.ui.resources.devices_meter_free
import dev.whsp.ui.resources.devices_meter_full
import dev.whsp.ui.resources.devices_meter_no_limit
import dev.whsp.ui.resources.devices_names_sealed
import dev.whsp.ui.resources.devices_reading
import dev.whsp.ui.resources.devices_remove_confirm
import dev.whsp.ui.resources.devices_remove_confirm_browser
import dev.whsp.ui.resources.devices_remove_text
import dev.whsp.ui.resources.devices_remove_title
import dev.whsp.ui.resources.devices_replace
import dev.whsp.ui.resources.devices_sealed_text
import dev.whsp.ui.resources.devices_sealed_title
import dev.whsp.ui.resources.devices_sentence
import dev.whsp.ui.resources.devices_sentence_no_limit
import dev.whsp.ui.resources.devices_server_sees_text
import dev.whsp.ui.resources.devices_server_sees_title
import dev.whsp.ui.resources.devices_suggestion
import dev.whsp.ui.resources.devices_title
import dev.whsp.ui.resources.devices_unlimited
import dev.whsp.ui.resources.devices_waiting
import dev.whsp.ui.resources.retry
import dev.whsp.ui.theme.WhspFontWeight
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// Free places are drawn as rows only while there are a few (design/devices.html, S3).
private const val FREE_ROWS_UP_TO = 3

/**
 * The account's devices (design/devices.html, P2–P4, P8, T1–T2, S2–S3): how many places are taken of the server's limit, each device
 * with when it was added and last active, this one marked and first, and an × that asks before removing one (it's signed out
 * there). When every place is taken and this device has none ([DevicesUiState.Success.waiting]) the device inactive the longest
 * comes first, with Replace. Two footnotes say what's sealed and what the server sees, and the limit.
 */
@Composable
fun DevicesScreen(
    uiState: DevicesUiState,
    onBack: () -> Unit,
    onRemove: (String) -> Unit,
    onReplace: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirming by rememberSaveable { mutableStateOf<String?>(null) }
    val max = (uiState as? DevicesUiState.Success)?.list?.max
    ScreenColumn(modifier) {
        BackBar(onBack)
        PageHeading(
            stringResource(Res.string.devices_title),
            description = stringResource(
                if (uiState is DevicesUiState.Success &&
                    max == null
                ) {
                    Res.string.devices_sentence_no_limit
                } else {
                    Res.string.devices_sentence
                },
            ),
        )
        when (uiState) {
            DevicesUiState.Loading -> Busy(stringResource(Res.string.devices_reading))
            is DevicesUiState.Error -> {
                FormAlert(uiState.message.text())
                Button(stringResource(Res.string.retry), onClick = onRetry, variant = ButtonVariant.Secondary)
            }
            is DevicesUiState.Success -> Devices(uiState, onAsk = { confirming = it }, onReplace = onReplace)
        }
    }
    val shown = uiState as? DevicesUiState.Success
    val asked = shown?.list?.devices?.firstOrNull { it.id == confirming }
    // Closed once the device has gone (or was never there), so a removal that went through takes the dialog away.
    Dialog(
        visible = asked != null,
        onDismiss = { confirming = null },
        title = stringResource(Res.string.devices_remove_title, asked?.title().orEmpty()),
        text = stringResource(Res.string.devices_remove_text),
    ) {
        RemoveActions(
            busy = asked != null && shown.removing == asked.id,
            browser = asked?.browser == true,
            onRemove = { asked?.let { onRemove(it.id) } },
            onKeep = { confirming = null },
        )
    }
}

/** Keep it, and the red Remove device (or browser), which spins while it goes. */
// Both go into the dialog's row of actions, which lays them out; a wrapper here would break that row.
@Suppress("MultipleEmitters")
@Composable
internal fun RemoveActions(busy: Boolean, browser: Boolean, onRemove: () -> Unit, onKeep: () -> Unit) {
    Button(stringResource(Res.string.devices_keep), onClick = onKeep, variant = ButtonVariant.Secondary, enabled = !busy)
    val remove = if (browser) Res.string.devices_remove_confirm_browser else Res.string.devices_remove_confirm
    Button(stringResource(remove), onClick = onRemove, variant = ButtonVariant.Destructive, busy = busy)
}

// Its parts go straight into the screen's column, 24 dp apart as every part of a screen; a wrapper would lose that spacing.
@Suppress("MultipleEmitters")
@Composable
private fun Devices(uiState: DevicesUiState.Success, onAsk: (String) -> Unit, onReplace: (String) -> Unit) {
    val list = uiState.list
    val suggestion = list.suggestion.takeIf { uiState.waiting }
    FormAlert(uiState.error?.text())
    when {
        uiState.waiting -> FormAlert(stringResource(Res.string.devices_waiting), tone = AlertTone.Warning, icon = Lucide.TriangleAlert)
        list.full -> FormAlert(stringResource(Res.string.devices_full), tone = AlertTone.Warning, icon = Lucide.TriangleAlert)
    }
    if (suggestion != null) {
        SuggestionCard(
            label = stringResource(Res.string.devices_suggestion),
            replace = stringResource(Res.string.devices_replace, suggestion.title()),
            onReplace = { onReplace(suggestion.id) },
            busy = uiState.replacing == suggestion.id,
        ) { DeviceEntry(suggestion, uiState.nowMs) }
    }
    Card(
        label = stringResource(Res.string.devices_label),
        meta = stringResource(Res.string.devices_names_sealed),
        metaLead = { Icon(Lucide.Lock, contentDescription = null, tint = WhspTheme.colors.accent, modifier = Modifier.size(12.dp)) },
        padded = false,
    ) {
        Meter(list)
        // The suggestion is listed last, under the others it was picked from.
        val rows = if (suggestion == null) list.devices else list.devices - suggestion + suggestion
        rows.forEach { device ->
            DeviceEntry(device, uiState.nowMs, divider = true, onRemove = { onAsk(device.id) }.takeUnless { uiState.busy })
        }
        val free = list.max?.let { it - list.devices.size } ?: 0
        if (free in 1..FREE_ROWS_UP_TO) repeat(free) { FreePlaceRow(stringResource(Res.string.devices_free_place)) }
    }
    Footnotes(list.max)
}

@Composable
private fun Meter(list: DeviceList) {
    val taken = list.devices.size
    val max = list.max
    DeviceMeter(
        taken = taken,
        max = max,
        count = stringResource(Res.string.devices_meter, taken.toString(), max?.toString() ?: stringResource(Res.string.devices_unlimited)),
        state = when {
            max == null -> stringResource(Res.string.devices_meter_no_limit)
            taken >= max -> stringResource(Res.string.devices_meter_full)
            else -> stringResource(Res.string.devices_meter_free, (max - taken).toString())
        },
    )
}

/** What's sealed, then what the server sees (the second makes the first believable), then the server's limit. */
@Composable
private fun Footnotes(max: Int?) {
    val lead = SpanStyle(fontWeight = WhspFontWeight.semibold, color = WhspTheme.colors.fgMuted)
    val sealedTitle = stringResource(Res.string.devices_sealed_title)
    val sealedText = stringResource(Res.string.devices_sealed_text)
    val seesTitle = stringResource(Res.string.devices_server_sees_title)
    val seesText = stringResource(Res.string.devices_server_sees_text)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        Footnote(
            buildAnnotatedString {
                withStyle(lead) { append(sealedTitle) }
                append(" ")
                append(sealedText)
                append("\n")
                withStyle(lead) { append(seesTitle) }
                append(" ")
                append(seesText)
            },
            icon = Lucide.Lock,
        )
        Footnote(
            if (max == null) stringResource(Res.string.devices_limit_note_none) else pluralStringResource(Res.plurals.devices_limit_note, max, max),
            icon = Lucide.Info,
        )
    }
}
