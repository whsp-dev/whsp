package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_alert_danger
import dev.whsp.ui.resources.sample_alert_success
import dev.whsp.ui.resources.sample_alert_warning
import dev.whsp.ui.resources.sample_busy
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Alerts() {
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        FormAlert(stringResource(Res.string.sample_alert_danger))
        FormAlert(stringResource(Res.string.sample_alert_warning), tone = AlertTone.Warning)
        FormAlert(stringResource(Res.string.sample_alert_success), tone = AlertTone.Success)
        Busy(stringResource(Res.string.sample_busy))
    }
}
