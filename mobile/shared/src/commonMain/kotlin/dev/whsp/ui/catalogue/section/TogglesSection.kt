package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.whsp.ui.components.selection.PriorityPicker
import dev.whsp.ui.components.selection.ThemeToggle
import dev.whsp.ui.components.selection.Toggle
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_priority
import dev.whsp.ui.resources.sample_toggle_low
import dev.whsp.ui.resources.sample_toggle_server
import dev.whsp.ui.resources.sample_toggle_urgent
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
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
        Toggle(urgent, { urgent = it }, label = stringResource(Res.string.sample_toggle_urgent))
        Toggle(low, { low = it }, label = stringResource(Res.string.sample_toggle_low))
        Toggle(checked = false, onCheckedChange = {}, label = stringResource(Res.string.sample_toggle_server), enabled = false)
        ThemeToggle(theme, { theme = it })
        PriorityPicker(priority, { priority = it }, label = stringResource(Res.string.sample_priority))
    }
}
