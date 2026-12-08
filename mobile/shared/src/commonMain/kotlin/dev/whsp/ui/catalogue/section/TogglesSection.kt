package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.whsp.ui.components.selection.ChoiceCards
import dev.whsp.ui.components.selection.ChoiceOption
import dev.whsp.ui.components.selection.PriorityPicker
import dev.whsp.ui.components.selection.ThemeToggle
import dev.whsp.ui.components.selection.Toggle
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_priority
import dev.whsp.ui.resources.sample_server
import dev.whsp.ui.resources.sample_toggle_low
import dev.whsp.ui.resources.sample_toggle_server
import dev.whsp.ui.resources.sample_toggle_urgent
import dev.whsp.ui.resources.topic_kind_fixed
import dev.whsp.ui.resources.topic_kind_label
import dev.whsp.ui.resources.topic_kind_sealed
import dev.whsp.ui.resources.topic_kind_sealed_note
import dev.whsp.ui.resources.topic_kind_webhook
import dev.whsp.ui.resources.topic_kind_webhook_note
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.topic.DEFAULT_PRIORITY
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Toggles() {
    var urgent by remember { mutableStateOf(true) }
    var low by remember { mutableStateOf(false) }
    var theme by remember { mutableStateOf(ThemeChoice.System) }
    var priority by remember { mutableStateOf(DEFAULT_PRIORITY) }
    var webhook by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
        Toggle(urgent, { urgent = it }, label = stringResource(Res.string.sample_toggle_urgent))
        Toggle(low, { low = it }, label = stringResource(Res.string.sample_toggle_low))
        Toggle(checked = false, onCheckedChange = {}, label = stringResource(Res.string.sample_toggle_server), enabled = false)
        ThemeToggle(theme, { theme = it })
        PriorityPicker(priority, { priority = it }, label = stringResource(Res.string.sample_priority))
        ChoiceCards(
            legend = stringResource(Res.string.topic_kind_label),
            options = listOf(
                ChoiceOption(false, stringResource(Res.string.topic_kind_sealed), Lucide.Lock, stringResource(Res.string.topic_kind_sealed_note)),
                ChoiceOption(
                    true,
                    stringResource(Res.string.topic_kind_webhook),
                    Lucide.Webhook,
                    stringResource(Res.string.topic_kind_webhook_note, stringResource(Res.string.sample_server)),
                ),
            ),
            selected = webhook,
            onSelect = { webhook = it },
            hint = stringResource(Res.string.topic_kind_fixed),
        )
    }
}
