package dev.whsp.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAutofillManager
import com.composeunstyled.Text
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.FieldWithError
import dev.whsp.ui.components.field.PasswordField
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.components.text.TextLink
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.delete_account_backups
import dev.whsp.ui.resources.delete_account_busy
import dev.whsp.ui.resources.delete_account_explainer
import dev.whsp.ui.resources.delete_account_panel
import dev.whsp.ui.resources.delete_account_panel_meta
import dev.whsp.ui.resources.delete_account_password
import dev.whsp.ui.resources.delete_account_submit
import dev.whsp.ui.resources.delete_account_subscription
import dev.whsp.ui.resources.delete_account_title
import dev.whsp.ui.resources.delete_account_whats_kept
import dev.whsp.ui.resources.home_signed_in
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Deleting the account (the web's Account page): what goes, what backups keep for a while, then the password and a destructive
 * button. The card's rule stays at rest: nothing here should look inviting. A subscription that renews is warned of first: deleting
 * the account doesn't cancel it.
 */
@Composable
fun DeleteAccountScreen(uiState: DeleteAccountUiState, onBack: () -> Unit, onDelete: (String) -> Unit, onReadMore: () -> Unit, modifier: Modifier = Modifier) {
    val password = remember { TextFieldState() }
    val autofill = LocalAutofillManager.current
    val submit = {
        // Nothing here is worth saving, least of all the password of an account about to go.
        autofill?.cancel()
        onDelete(password.text.toString())
    }
    val colors = WhspTheme.colors
    ScreenColumn(modifier) {
        BackBar(
            onBack = {
                autofill?.cancel()
                onBack()
            },
        )
        PageHeading(
            stringResource(Res.string.delete_account_title),
            description = stringResource(Res.string.home_signed_in, uiState.email),
        )
        Card(
            label = stringResource(Res.string.delete_account_panel),
            meta = stringResource(Res.string.delete_account_panel_meta),
            active = false,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
                if (uiState.renews) FormAlert(stringResource(Res.string.delete_account_subscription), tone = AlertTone.Warning)
                Text(stringResource(Res.string.delete_account_explainer), style = WhspTheme.type.prose, color = colors.fgMuted)
                Text(stringResource(Res.string.delete_account_backups), style = WhspTheme.type.prose, color = colors.fgMuted)
                TextLink(stringResource(Res.string.delete_account_whats_kept), onClick = onReadMore)
                FieldWithError(uiState.passwordError?.text()) {
                    PasswordField(
                        state = password,
                        label = stringResource(Res.string.delete_account_password),
                        enabled = !uiState.busy,
                        isError = uiState.passwordError != null,
                        onKeyboardAction = { submit() },
                    )
                }
                FormAlert(uiState.error?.text())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
                    Button(
                        text = stringResource(Res.string.delete_account_submit),
                        onClick = submit,
                        variant = ButtonVariant.Destructive,
                        icon = Lucide.Trash2,
                        busy = uiState.busy,
                    )
                    Busy(if (uiState.busy) stringResource(Res.string.delete_account_busy) else null, spinner = false)
                }
            }
        }
    }
}
