package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.field.PasswordField
import dev.whsp.ui.components.field.TextField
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
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Fields() {
    val email = rememberTextFieldState(stringResource(Res.string.sample_email))
    val empty = rememberTextFieldState()
    val password = rememberTextFieldState(stringResource(Res.string.sample_password))
    val emailLabel = stringResource(Res.string.sample_email_label)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        TextField(email, label = emailLabel)
        TextField(empty, label = stringResource(Res.string.sample_topic_name_label), placeholder = stringResource(Res.string.sample_topic))
        PasswordField(password, label = stringResource(Res.string.sample_password_label))
        TextField(rememberTextFieldState(stringResource(Res.string.sample_email_wrong)), label = emailLabel, isError = true)
        TextField(
            rememberTextFieldState(stringResource(Res.string.sample_server)),
            label = stringResource(Res.string.sample_server_label),
            enabled = false,
        )
    }
}
