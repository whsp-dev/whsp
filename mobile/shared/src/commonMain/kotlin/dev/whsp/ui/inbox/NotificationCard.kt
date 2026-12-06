package dev.whsp.ui.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.notifications_card_ask
import dev.whsp.ui.resources.notifications_card_label
import dev.whsp.ui.resources.notifications_card_settings
import dev.whsp.ui.resources.notifications_not_now
import dev.whsp.ui.resources.notifications_open_settings
import dev.whsp.ui.resources.notifications_turn_on
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Why notifications are worth turning on, after the system's own question was refused: what they're for and that the server never
 * reads them, with a way to turn them on ([ask] says whether the system asks again or its settings open) and "Not now".
 */
@Composable
internal fun NotificationCard(ask: NotificationAsk, onTurnOn: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    Card(label = stringResource(Res.string.notifications_card_label), modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
            Text(
                stringResource(if (ask == NotificationAsk.Ask) Res.string.notifications_card_ask else Res.string.notifications_card_settings),
                style = WhspTheme.type.sentence,
                color = WhspTheme.colors.fgMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
                Button(
                    stringResource(if (ask == NotificationAsk.Ask) Res.string.notifications_turn_on else Res.string.notifications_open_settings),
                    onClick = onTurnOn,
                    size = ButtonSize.Sm,
                    icon = Lucide.Bell,
                )
                Button(stringResource(Res.string.notifications_not_now), onClick = onNotNow, variant = ButtonVariant.Ghost, size = ButtonSize.Sm)
            }
        }
    }
}
