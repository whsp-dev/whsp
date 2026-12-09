package dev.whsp.ui.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.composeunstyled.Text
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.spaceBetween
import dev.whsp.ui.common.text
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.AccountContentTypes
import dev.whsp.ui.components.field.FieldWithError
import dev.whsp.ui.components.field.PasswordField
import dev.whsp.ui.components.field.TextField
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.components.text.TextLink
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.email
import dev.whsp.ui.resources.password
import dev.whsp.ui.resources.sign_in
import dev.whsp.ui.resources.sign_in_card
import dev.whsp.ui.resources.sign_in_create_one
import dev.whsp.ui.resources.sign_in_deleted
import dev.whsp.ui.resources.sign_in_description
import dev.whsp.ui.resources.sign_in_expired
import dev.whsp.ui.resources.sign_in_forgot
import dev.whsp.ui.resources.sign_in_kdf
import dev.whsp.ui.resources.sign_in_no_account
import dev.whsp.ui.resources.sign_in_not_you
import dev.whsp.ui.resources.sign_in_switch
import dev.whsp.ui.resources.unlock
import dev.whsp.ui.resources.unlock_card
import dev.whsp.ui.resources.unlock_description
import dev.whsp.ui.resources.unlock_title
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Sign-in, or the unlock of a locked account (`/app/sign-in`): the email and password in a card that says the key derivation runs
 * here, the busy step while it does, and the ways in besides: create an account, switch account, forgot password.
 */
@Composable
fun SignInScreen(
    uiState: SignInUiState,
    onSubmit: (email: String, password: String) -> Unit,
    onCreateAccount: () -> Unit,
    onSwitchAccount: () -> Unit,
    onForgotPassword: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val email = rememberTextFieldState()
    // Never saved with the screen's state: a password doesn't belong in a saved instance state.
    val password = remember { TextFieldState() }
    val locked = uiState.lockedEmail
    val autofill = LocalAutofillManager.current
    ScreenColumn(modifier) {
        Logo()
        PageHeading(
            title = stringResource(if (locked != null) Res.string.unlock_title else Res.string.sign_in),
            description = when {
                uiState.deleted -> stringResource(Res.string.sign_in_deleted)
                locked != null -> stringResource(Res.string.unlock_description, locked)
                else -> stringResource(Res.string.sign_in_description)
            },
        )
        if (uiState.expired) FormAlert(stringResource(Res.string.sign_in_expired))
        SignInCard(uiState, email, password, onSubmit = { onSubmit(email.text.toString(), password.text.toString()) })
        OtherWaysIn(
            locked = locked != null,
            onCreateAccount = {
                autofill?.cancel()
                onCreateAccount()
            },
            onSwitchAccount = {
                autofill?.cancel()
                onSwitchAccount()
            },
            onForgotPassword = onForgotPassword,
        )
    }
}

@Composable
private fun SignInCard(uiState: SignInUiState, email: TextFieldState, password: TextFieldState, onSubmit: () -> Unit) {
    val locked = uiState.lockedEmail != null
    Card(
        label = stringResource(if (locked) Res.string.unlock_card else Res.string.sign_in_card),
        meta = stringResource(Res.string.sign_in_kdf),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
            if (!locked) {
                FieldWithError(uiState.emailError?.text()) {
                    TextField(
                        state = email,
                        label = stringResource(Res.string.email),
                        enabled = !uiState.busy,
                        isError = uiState.emailError != null,
                        contentType = AccountContentTypes.Email,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                    )
                }
            }
            FieldWithError(uiState.passwordError?.text()) {
                PasswordField(
                    state = password,
                    label = stringResource(Res.string.password),
                    enabled = !uiState.busy,
                    isError = uiState.passwordError != null,
                    onKeyboardAction = { onSubmit() },
                )
            }
            FormAlert(uiState.error?.text())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
                Button(
                    text = stringResource(if (locked) Res.string.unlock else Res.string.sign_in),
                    onClick = onSubmit,
                    icon = if (locked) Lucide.LockOpen else Lucide.LogIn,
                    busy = uiState.busy,
                )
                Busy(uiState.step?.text(), spinner = false)
            }
        }
    }
}

/** "No account? Create one" (or, unlocking, "Not you? Switch account") and "Forgot password?", apart, wrapping on a narrow phone. */
@Composable
private fun OtherWaysIn(locked: Boolean, onCreateAccount: () -> Unit, onSwitchAccount: () -> Unit, onForgotPassword: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = spaceBetween(WhspTheme.spacing.six),
        verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one)) {
            val muted = WhspTheme.colors.fgMuted
            if (locked) {
                Text(stringResource(Res.string.sign_in_not_you), style = WhspTheme.type.small, color = muted)
                TextLink(stringResource(Res.string.sign_in_switch), style = WhspTheme.type.small, onClick = onSwitchAccount)
            } else {
                Text(stringResource(Res.string.sign_in_no_account), style = WhspTheme.type.small, color = muted)
                TextLink(stringResource(Res.string.sign_in_create_one), style = WhspTheme.type.small, onClick = onCreateAccount)
            }
        }
        TextLink(stringResource(Res.string.sign_in_forgot), style = WhspTheme.type.small, onClick = onForgotPassword)
    }
}
