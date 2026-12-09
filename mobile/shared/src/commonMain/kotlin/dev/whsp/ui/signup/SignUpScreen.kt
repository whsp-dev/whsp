package dev.whsp.ui.signup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.common.text
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.field.AccountContentTypes
import dev.whsp.ui.components.field.FieldWithError
import dev.whsp.ui.components.field.PasswordField
import dev.whsp.ui.components.field.PasswordStrengthMeter
import dev.whsp.ui.components.field.TextField
import dev.whsp.ui.components.platform.HumanCheckEvent
import dev.whsp.ui.components.platform.HumanCheckFrame
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.components.text.TextLink
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.email
import dev.whsp.ui.resources.password
import dev.whsp.ui.resources.retry
import dev.whsp.ui.resources.sign_in
import dev.whsp.ui.resources.sign_up_asking
import dev.whsp.ui.resources.sign_up_button
import dev.whsp.ui.resources.sign_up_card
import dev.whsp.ui.resources.sign_up_check_failed
import dev.whsp.ui.resources.sign_up_check_hint
import dev.whsp.ui.resources.sign_up_closed
import dev.whsp.ui.resources.sign_up_description
import dev.whsp.ui.resources.sign_up_have_account
import dev.whsp.ui.resources.sign_up_meta
import dev.whsp.ui.resources.sign_up_title
import dev.whsp.ui.resources.strength_empty
import dev.whsp.ui.resources.strength_label
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// The Turnstile widget's own height (65 px) and the line its test keys add under it.
private val HumanCheckHeight = 80.dp

/**
 * Sign-up (`/app/sign-up`): the config first, then the email, a new password with its strength, the human check when the server
 * asks for one, and Create account, which waits for the check. [humanCheckShown] false holds its
 * place empty (while the screen slides in).
 */
@Composable
fun SignUpScreen(
    uiState: SignUpUiState,
    onSubmit: (email: String, password: String) -> Unit,
    onHumanCheck: (HumanCheckEvent) -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    humanCheckShown: Boolean = true,
) {
    val autofill = LocalAutofillManager.current
    val cancelAndSignIn = {
        autofill?.cancel()
        onSignIn()
    }
    ScreenColumn(modifier) {
        Logo()
        PageHeading(title = stringResource(Res.string.sign_up_title))
        when (uiState) {
            SignUpUiState.Loading -> Busy(stringResource(Res.string.sign_up_asking))
            is SignUpUiState.Error -> {
                FormAlert(uiState.message.text())
                Button(stringResource(Res.string.retry), onClick = onRetry, variant = ButtonVariant.Secondary)
            }
            SignUpUiState.Closed -> {
                Text(stringResource(Res.string.sign_up_closed), style = WhspTheme.type.sentence, color = WhspTheme.colors.fgMuted)
                TextLink(stringResource(Res.string.sign_in), style = WhspTheme.type.small, onClick = cancelAndSignIn)
            }
            is SignUpUiState.Ready -> Form(uiState, humanCheckShown, onSubmit, onHumanCheck, cancelAndSignIn)
        }
    }
}

@Composable
private fun Form(
    uiState: SignUpUiState.Ready,
    humanCheckShown: Boolean,
    onSubmit: (email: String, password: String) -> Unit,
    onHumanCheck: (HumanCheckEvent) -> Unit,
    onSignIn: () -> Unit,
) {
    val email = rememberTextFieldState()
    // Never saved with the screen's state: a password doesn't belong in a saved instance state.
    val password = remember { TextFieldState() }
    val colors = WhspTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.six)) {
        Text(stringResource(Res.string.sign_up_description), style = WhspTheme.type.prose, color = colors.fgMuted)
        Card(label = stringResource(Res.string.sign_up_card), meta = stringResource(Res.string.sign_up_meta)) {
            Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
                FieldWithError(uiState.emailError?.text()) {
                    TextField(
                        state = email,
                        label = stringResource(Res.string.email),
                        enabled = !uiState.busy,
                        isError = uiState.emailError != null,
                        contentType = AccountContentTypes.NewEmail,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                    )
                }
                FieldWithError(uiState.passwordError?.text()) {
                    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
                        PasswordField(
                            state = password,
                            label = stringResource(Res.string.password),
                            enabled = !uiState.busy,
                            isError = uiState.passwordError != null,
                            contentType = ContentType.NewPassword,
                        )
                        StrengthFor(password.text.toString(), email.text.toString())
                    }
                }
                if (uiState.humanCheckUrl != null) HumanCheck(uiState.humanCheckUrl, uiState, humanCheckShown, onHumanCheck)
                FormAlert(uiState.error?.text())
                SubmitRow(uiState) { onSubmit(email.text.toString(), password.text.toString()) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one)) {
            Text(stringResource(Res.string.sign_up_have_account), style = WhspTheme.type.small, color = colors.fgMuted)
            TextLink(stringResource(Res.string.sign_in), style = WhspTheme.type.small, onClick = onSignIn)
        }
    }
}

/** The meter and hint under a new password. */
@Composable
private fun StrengthFor(password: String, email: String) {
    val rating = passwordStrength(password, email)
    PasswordStrengthMeter(
        score = rating.score,
        level = if (password.isEmpty()) null else rating.level.text(),
        hint = if (password.isEmpty()) stringResource(Res.string.strength_empty) else rating.hint?.text(),
        label = stringResource(Res.string.strength_label),
    )
}

/** The human check in the theme showing, or its space held until [shown] (the screen's slide has ended), then why it failed. */
@Composable
private fun HumanCheck(url: String, uiState: SignUpUiState.Ready, shown: Boolean, onHumanCheck: (HumanCheckEvent) -> Unit) {
    if (shown) {
        key(uiState.humanCheckAttempt) {
            HumanCheckFrame(humanCheckPage(url, WhspTheme.isDark), onHumanCheck, Modifier.fillMaxWidth().height(HumanCheckHeight))
        }
    } else {
        Spacer(Modifier.fillMaxWidth().height(HumanCheckHeight))
    }
    if (uiState.checkFailed) FormAlert(stringResource(Res.string.sign_up_check_failed))
}

/** Create account, what it's doing while it works (the words alone: the button spins), or that the human check comes first. */
@Composable
private fun SubmitRow(uiState: SignUpUiState.Ready, onSubmit: () -> Unit) {
    FlowRow(
        verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            text = stringResource(Res.string.sign_up_button),
            onClick = onSubmit,
            icon = Lucide.UserPlus,
            busy = uiState.busy,
            enabled = !uiState.awaitingCheck,
        )
        Busy(uiState.step?.text(makingAccount = true), spinner = false)
        if (uiState.awaitingCheck && !uiState.checkFailed && !uiState.busy) {
            Text(stringResource(Res.string.sign_up_check_hint), style = WhspTheme.type.sentence, color = WhspTheme.colors.fgMuted)
        }
    }
}
