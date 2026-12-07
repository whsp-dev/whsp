package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.field.AccountContentTypes
import dev.whsp.ui.components.field.PasswordField
import dev.whsp.ui.components.field.PasswordStrengthMeter
import dev.whsp.ui.components.field.TextField
import dev.whsp.ui.components.text.TextLink
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_email
import dev.whsp.ui.resources.sample_email_label
import dev.whsp.ui.resources.sample_email_wrong
import dev.whsp.ui.resources.sample_password
import dev.whsp.ui.resources.sample_password_label
import dev.whsp.ui.resources.sample_server
import dev.whsp.ui.resources.sample_server_label
import dev.whsp.ui.resources.sample_topic
import dev.whsp.ui.resources.sample_topic_name_label
import dev.whsp.ui.resources.sign_in_forgot
import dev.whsp.ui.resources.strength_good
import dev.whsp.ui.resources.strength_label
import dev.whsp.ui.resources.strength_nearly_strong
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Fields() {
    val email = rememberTextFieldState(stringResource(Res.string.sample_email))
    val empty = rememberTextFieldState()
    val password = rememberTextFieldState(stringResource(Res.string.sample_password))
    val emailLabel = stringResource(Res.string.sample_email_label)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        TextField(email, label = emailLabel, contentType = AccountContentTypes.Email)
        TextField(empty, label = stringResource(Res.string.sample_topic_name_label), placeholder = stringResource(Res.string.sample_topic))
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
            PasswordField(password, label = stringResource(Res.string.sample_password_label))
            PasswordStrengthMeter(
                score = 3,
                level = stringResource(Res.string.strength_good),
                hint = stringResource(Res.string.strength_nearly_strong),
                label = stringResource(Res.string.strength_label),
            )
        }
        TextLink(stringResource(Res.string.sign_in_forgot), style = WhspTheme.type.small, onClick = {})
        TextField(rememberTextFieldState(stringResource(Res.string.sample_email_wrong)), label = emailLabel, isError = true)
        TextField(
            rememberTextFieldState(stringResource(Res.string.sample_server)),
            label = stringResource(Res.string.sample_server_label),
            enabled = false,
        )
    }
}
