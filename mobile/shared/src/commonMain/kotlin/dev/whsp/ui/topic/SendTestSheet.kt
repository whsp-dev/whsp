package dev.whsp.ui.topic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.FieldHint
import dev.whsp.ui.components.field.Labelled
import dev.whsp.ui.components.field.TextArea
import dev.whsp.ui.components.field.TextField
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.components.selection.PriorityPicker
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.send_body_label
import dev.whsp.ui.resources.send_intro
import dev.whsp.ui.resources.send_priority_label
import dev.whsp.ui.resources.send_sending
import dev.whsp.ui.resources.send_sent
import dev.whsp.ui.resources.send_sent_alert
import dev.whsp.ui.resources.send_submit
import dev.whsp.ui.resources.send_title
import dev.whsp.ui.resources.send_title_label
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Send a test to topic [name] (docs/MOBILE.md, A5): a title, the message and its priority, sealed on the phone as `whsp pub`
 * would, kept for the server's default lifetime. While it goes, the fields are read-only and the line under them says so; once
 * sent, a success line above the button, which reads Sent for a moment ([justSent]). The text stays, to send again.
 */
@Composable
fun SendTestSheet(
    visible: Boolean,
    name: String,
    title: TextFieldState,
    body: TextFieldState,
    priority: Int,
    busy: Boolean,
    sent: Boolean,
    justSent: Boolean,
    error: String?,
    onPriority: (Int) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(visible = visible, onDismiss = onDismiss, label = stringResource(Res.string.send_title, name)) {
        SendTestForm(title, body, priority, busy, sent, justSent, error, onPriority, onSubmit)
    }
}

/** What [SendTestSheet] holds: what it says, the fields, how it went, and Send. */
@Composable
internal fun SendTestForm(
    title: TextFieldState,
    body: TextFieldState,
    priority: Int,
    busy: Boolean,
    sent: Boolean,
    justSent: Boolean,
    error: String?,
    onPriority: (Int) -> Unit,
    onSubmit: () -> Unit,
) {
    val spacing = WhspTheme.spacing
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.four)) {
        Text(stringResource(Res.string.send_intro), style = WhspTheme.type.prose, color = WhspTheme.colors.fgMuted)
        if (sent) FormAlert(stringResource(Res.string.send_sent_alert), tone = AlertTone.Success)
        FormAlert(error)
        TextField(
            title,
            label = stringResource(Res.string.send_title_label),
            enabled = !busy,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.oneHalf)) {
            TextArea(body, label = stringResource(Res.string.send_body_label), enabled = !busy)
            if (busy) FieldHint(stringResource(Res.string.send_sending))
        }
        val priorityLabel = stringResource(Res.string.send_priority_label)
        Labelled(priorityLabel, enabled = !busy) { PriorityPicker(priority, onPriority, label = priorityLabel, enabled = !busy) }
        Button(
            stringResource(if (justSent) Res.string.send_sent else Res.string.send_submit),
            onClick = onSubmit,
            modifier = Modifier.fillMaxWidth(),
            icon = if (justSent) Lucide.Check else Lucide.Send,
            busy = busy,
            enabled = body.text.isNotBlank(),
        )
    }
}
