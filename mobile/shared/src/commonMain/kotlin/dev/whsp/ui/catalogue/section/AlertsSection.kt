package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.feedback.AlertTone
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.inbox_muted_note
import dev.whsp.ui.resources.inbox_unmute
import dev.whsp.ui.resources.notifications_card_ask
import dev.whsp.ui.resources.sample_alert_danger
import dev.whsp.ui.resources.sample_alert_warning
import dev.whsp.ui.resources.sample_busy
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Alerts() {
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        FormAlert(stringResource(Res.string.sample_alert_danger))
        FormAlert(stringResource(Res.string.sample_alert_warning), tone = AlertTone.Warning)
        FormAlert(stringResource(Res.string.notifications_card_ask), tone = AlertTone.Accent, icon = Lucide.Bell)
        FormAlert(stringResource(Res.string.inbox_muted_note), tone = AlertTone.Muted) {
            Button(
                stringResource(Res.string.inbox_unmute),
                onClick = {},
                variant = ButtonVariant.Secondary,
                size = ButtonSize.Sm,
                icon = Lucide.Bell,
            )
        }
        Busy(stringResource(Res.string.sample_busy))
    }
}
