package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_card_body
import dev.whsp.ui.resources.sample_card_footer
import dev.whsp.ui.resources.sample_card_label
import dev.whsp.ui.resources.sample_card_rest_body
import dev.whsp.ui.resources.sample_card_rest_label
import dev.whsp.ui.resources.sample_devices
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Cards() {
    val muted = WhspTheme.colors.fgMuted
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four)) {
        Card(label = stringResource(Res.string.sample_card_label), meta = pluralStringResource(Res.plurals.sample_devices, 2, 2)) {
            Text(stringResource(Res.string.sample_card_body), style = WhspTheme.type.sentence, color = muted)
        }
        Card(
            label = stringResource(Res.string.sample_card_rest_label),
            active = false,
            footer = {
                // A footer brings its own padding, as on the web.
                Text(
                    stringResource(Res.string.sample_card_footer),
                    style = WhspTheme.type.caption,
                    color = muted,
                    modifier = Modifier.padding(horizontal = WhspTheme.spacing.four, vertical = WhspTheme.spacing.two),
                )
            },
        ) {
            Text(stringResource(Res.string.sample_card_rest_body), style = WhspTheme.type.sentence, color = muted)
        }
    }
}
