package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.TextFieldWithButton
import dev.whsp.ui.recovery.CONFIRM_CHARS
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.recovery_confirm_button
import dev.whsp.ui.resources.recovery_confirm_label
import dev.whsp.ui.resources.recovery_confirm_wrong
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** The recovery key's check: at rest, then refused, its alert under the row. */
@Composable
internal fun FieldsWithButton() {
    val label = stringResource(Res.string.recovery_confirm_label, CONFIRM_CHARS)
    val button = stringResource(Res.string.recovery_confirm_button)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        TextFieldWithButton(rememberTextFieldState(), label = label, button = { Button(button, onClick = {}) })
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
            TextFieldWithButton(
                rememberTextFieldState(WRONG_ENDING),
                label = label,
                button = { Button(button, onClick = {}) },
                isError = true,
            )
            FormAlert(stringResource(Res.string.recovery_confirm_wrong, CONFIRM_CHARS))
        }
    }
}

// Not text: what a person typed, so no string resource (HardcodedTextTest).
private const val WRONG_ENDING = "5iMx-v"
