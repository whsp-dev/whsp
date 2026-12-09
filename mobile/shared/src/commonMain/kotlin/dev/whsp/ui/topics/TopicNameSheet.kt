package dev.whsp.ui.topics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import dev.whsp.client.TopicNames
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.FieldHint
import dev.whsp.ui.components.field.TextField
import dev.whsp.ui.components.overlay.BottomSheet
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_name_help
import dev.whsp.ui.resources.topic_name_label
import dev.whsp.ui.resources.topic_name_placeholder
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * A topic's name in a sheet: adding one ("New topic", Add) or renaming one (filled in, Save). Under the field, what a name takes,
 * or [nameError] when the name won't do; then [choice], when there's more to pick than the name (how a new topic receives
 * messages); [sheetError] (no connection, a refusal) above the button, which spins while it's saved and reads out [busyMessage].
 * The name stays as typed through a failure.
 */
@Composable
fun TopicNameSheet(
    visible: Boolean,
    title: String,
    name: TextFieldState,
    submit: String,
    busySubmit: String,
    busyMessage: String,
    icon: ImageVector,
    busy: Boolean,
    nameError: String?,
    sheetError: String?,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
    choice: (@Composable () -> Unit)? = null,
) {
    BottomSheet(visible = visible, onDismiss = onDismiss, label = title) {
        TopicNameForm(name, submit, busySubmit, busyMessage, icon, busy, nameError, sheetError, onSubmit, choice)
    }
}

/** What [TopicNameSheet] holds: the name, the line under it, any [choice], a failure, and the button. */
@Composable
internal fun TopicNameForm(
    name: TextFieldState,
    submit: String,
    busySubmit: String,
    busyMessage: String,
    icon: ImageVector,
    busy: Boolean,
    nameError: String?,
    sheetError: String?,
    onSubmit: () -> Unit,
    choice: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.oneHalf)) {
            TextField(
                name,
                label = stringResource(Res.string.topic_name_label),
                placeholder = stringResource(Res.string.topic_name_placeholder),
                enabled = !busy,
                isError = nameError != null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                onKeyboardAction = { onSubmit() },
            )
            when {
                nameError != null -> FieldHint(nameError, error = true)
                else -> FieldHint(stringResource(Res.string.topic_name_help, TopicNames.MAX.toString()))
            }
        }
        choice?.invoke()
        FormAlert(sheetError)
        // Quick, so no words on screen (design/LANGUAGE.md, Busy): what it's doing is read out from the button.
        Button(
            if (busy) busySubmit else submit,
            onClick = onSubmit,
            icon = icon,
            busy = busy,
            modifier =
            Modifier.fillMaxWidth().semantics {
                liveRegion = LiveRegionMode.Polite
                if (busy) stateDescription = busyMessage
            },
        )
    }
}
