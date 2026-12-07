package dev.whsp.ui.recovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.composeunstyled.Text
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.text
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.code.KeyField
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.TextFieldWithButton
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.recovery_card
import dev.whsp.ui.resources.recovery_confirm_button
import dev.whsp.ui.resources.recovery_confirm_label
import dev.whsp.ui.resources.recovery_description
import dev.whsp.ui.resources.recovery_share
import dev.whsp.ui.resources.recovery_title
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * The recovery key, shown this once after sign-up (`RecoveryKeyStep.svelte`): shared (the sheet has copy and the password
 * managers), then its last characters typed back before going on, the field and its button on one row as on the web. Unlike the
 * web there is no file to save: on a phone it would stay on the phone.
 */
@Composable
fun RecoveryKeyScreen(uiState: RecoveryKeyUiState, onConfirm: (typed: String) -> Unit, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val typed = rememberTextFieldState()
    ScreenColumn(modifier) {
        Logo()
        PageHeading(title = stringResource(Res.string.recovery_title))
        Text(stringResource(Res.string.recovery_description), style = WhspTheme.type.prose, color = colors.fgMuted)
        Card(label = stringResource(Res.string.recovery_card), meta = uiState.email) {
            KeyField(uiState.recoveryKey, label = stringResource(Res.string.recovery_share), accent = true, share = true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
            TextFieldWithButton(
                state = typed,
                label = stringResource(Res.string.recovery_confirm_label, CONFIRM_CHARS),
                button = { Button(stringResource(Res.string.recovery_confirm_button), onClick = { onConfirm(typed.text.toString()) }) },
                isError = uiState.error != null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { onConfirm(typed.text.toString()) },
            )
            FormAlert(uiState.error?.text())
        }
    }
}
