package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonSize
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_button_deleting
import dev.whsp.ui.resources.sample_button_destructive
import dev.whsp.ui.resources.sample_button_ghost
import dev.whsp.ui.resources.sample_button_large
import dev.whsp.ui.resources.sample_button_off
import dev.whsp.ui.resources.sample_button_primary
import dev.whsp.ui.resources.sample_button_secondary
import dev.whsp.ui.resources.sample_button_small
import dev.whsp.ui.resources.sample_button_xs
import dev.whsp.ui.resources.sample_delete
import dev.whsp.ui.resources.sample_mute
import dev.whsp.ui.resources.sample_rename
import dev.whsp.ui.resources.sample_topic
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The name each variant shows in the catalogue. */
private val ButtonVariant.sampleName: StringResource
    get() = when (this) {
        ButtonVariant.Primary -> Res.string.sample_button_primary
        ButtonVariant.Secondary -> Res.string.sample_button_secondary
        ButtonVariant.Ghost -> Res.string.sample_button_ghost
        ButtonVariant.Destructive -> Res.string.sample_button_destructive
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Buttons() {
    val gap = Arrangement.spacedBy(WhspTheme.spacing.two)
    val topic = stringResource(Res.string.sample_topic)
    Column(verticalArrangement = gap) {
        ButtonVariant.entries.forEach { variant ->
            FlowRow(horizontalArrangement = gap, itemVerticalAlignment = Alignment.CenterVertically) {
                Button(stringResource(variant.sampleName), onClick = {}, variant = variant, icon = Lucide.Send)
                Button(stringResource(Res.string.sample_button_small), onClick = {}, variant = variant, size = ButtonSize.Sm)
                Button(stringResource(Res.string.sample_button_xs), onClick = {}, variant = variant, size = ButtonSize.Xs)
                Button(stringResource(Res.string.sample_button_off), onClick = {}, variant = variant, size = ButtonSize.Sm, enabled = false)
            }
        }
        FlowRow(horizontalArrangement = gap, itemVerticalAlignment = Alignment.CenterVertically) {
            Button(stringResource(Res.string.sample_button_large), onClick = {}, size = ButtonSize.Lg)
            Button(stringResource(Res.string.sample_button_deleting), onClick = {}, icon = Lucide.Trash2, busy = true, variant = ButtonVariant.Secondary)
            IconButton(Lucide.Bell, label = stringResource(Res.string.sample_mute, topic), onClick = {})
            IconButton(Lucide.Pencil, label = stringResource(Res.string.sample_rename, topic), onClick = {})
            IconButton(Lucide.Trash2, label = stringResource(Res.string.sample_delete, topic), onClick = {}, variant = ButtonVariant.Secondary)
        }
    }
}
