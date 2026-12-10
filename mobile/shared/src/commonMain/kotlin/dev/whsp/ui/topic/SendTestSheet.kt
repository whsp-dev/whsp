package dev.whsp.ui.topic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.Labelled
import dev.whsp.ui.components.field.TextArea
import dev.whsp.ui.components.field.TextField
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.components.selection.PriorityPicker
import dev.whsp.ui.components.selection.SegmentedChoice
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.send_body_label
import dev.whsp.ui.resources.send_intro
import dev.whsp.ui.resources.send_intro_webhook
import dev.whsp.ui.resources.send_priority_label
import dev.whsp.ui.resources.send_sending
import dev.whsp.ui.resources.send_sent
import dev.whsp.ui.resources.send_status_sending
import dev.whsp.ui.resources.send_status_sending_webhook
import dev.whsp.ui.resources.send_status_sent
import dev.whsp.ui.resources.send_status_sent_webhook
import dev.whsp.ui.resources.send_submit
import dev.whsp.ui.resources.send_title
import dev.whsp.ui.resources.send_title_label
import dev.whsp.ui.resources.send_ttl_label
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Send a test to topic [name] (docs/MOBILE.md, A5): a title, the message, its priority and how long to keep it ([ttl], one of
 * [lifetimes]), sealed on the phone as `whsp pub` would. As the web's `SendForm`: the button says what's happening (Sending…, then Sent
 * for a moment, [justSent]) and the status line beside it says it in full (sealing, then sent and where to find it), the fields
 * read-only meanwhile. Once it went, the fields are cleared ([TopicRoute]), and the button stays at full strength while it says
 * Sent. To a [webhook] topic it's posted to the topic's URL instead, as any app would, and the server seals it; the words say so.
 */
@Composable
fun SendTestSheet(
    visible: Boolean,
    name: String,
    title: TextFieldState,
    body: TextFieldState,
    priority: Int,
    lifetimes: List<Int>,
    ttl: Int,
    busy: Boolean,
    sent: Boolean,
    justSent: Boolean,
    error: String?,
    onPriority: (Int) -> Unit,
    onTtl: (Int) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
    webhook: Boolean = false,
) {
    BottomSheet(visible = visible, onDismiss = onDismiss, label = stringResource(Res.string.send_title, name)) {
        SendTestForm(title, body, priority, lifetimes, ttl, busy, sent, justSent, error, onPriority, onTtl, onSubmit, webhook)
    }
}

/** What [SendTestSheet] holds: what it says, the fields, how it went, and Send. */
@Composable
internal fun SendTestForm(
    title: TextFieldState,
    body: TextFieldState,
    priority: Int,
    lifetimes: List<Int>,
    ttl: Int,
    busy: Boolean,
    sent: Boolean,
    justSent: Boolean,
    error: String?,
    onPriority: (Int) -> Unit,
    onTtl: (Int) -> Unit,
    onSubmit: () -> Unit,
    webhook: Boolean = false,
) {
    val spacing = WhspTheme.spacing
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.four)) {
        Text(
            stringResource(if (webhook) Res.string.send_intro_webhook else Res.string.send_intro),
            style = WhspTheme.type.prose,
            color = WhspTheme.colors.fgMuted,
        )
        FormAlert(error)
        TextField(
            title,
            label = stringResource(Res.string.send_title_label),
            enabled = !busy,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        TextArea(body, label = stringResource(Res.string.send_body_label), enabled = !busy)
        val priorityLabel = stringResource(Res.string.send_priority_label)
        Labelled(priorityLabel, enabled = !busy) { PriorityPicker(priority, onPriority, label = priorityLabel, enabled = !busy) }
        val ttlLabel = stringResource(Res.string.send_ttl_label)
        val names = lifetimes.map { it to lifetimeName(it) }
        Labelled(ttlLabel, enabled = !busy) { SegmentedChoice(names, ttl, onTtl, label = ttlLabel, enabled = !busy) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.four)) {
            Button(
                stringResource(
                    when {
                        busy -> Res.string.send_sending
                        justSent -> Res.string.send_sent
                        else -> Res.string.send_submit
                    },
                ),
                onClick = onSubmit,
                // The web's `min-w-28`: the button keeps its size as its word changes.
                modifier = Modifier.widthIn(min = SendButtonMinWidth),
                icon = if (justSent) Lucide.Check else Lucide.Send,
                busy = busy,
                // Cleared once it went: Sent still shows at full strength, and a press with nothing to send does nothing.
                enabled = justSent || body.text.isNotBlank(),
            )
            // As the web's `role="status"` line: words only, the spinner being the button's.
            val status =
                when {
                    busy -> stringResource(if (webhook) Res.string.send_status_sending_webhook else Res.string.send_status_sending)
                    sent -> stringResource(if (webhook) Res.string.send_status_sent_webhook else Res.string.send_status_sent)
                    else -> ""
                }
            Text(
                status,
                style = WhspTheme.type.caption,
                color = WhspTheme.colors.fgMuted,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private val SendButtonMinWidth = 112.dp
