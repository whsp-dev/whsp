package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.navigation.SettingRow
import dev.whsp.ui.components.selection.ThemeToggle
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_setting_danger
import dev.whsp.ui.resources.sample_setting_group
import dev.whsp.ui.resources.sample_setting_now
import dev.whsp.ui.resources.sample_setting_opens
import dev.whsp.ui.resources.sample_setting_value
import dev.whsp.ui.resources.theme
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Settings() {
    var theme by remember { mutableStateOf(ThemeChoice.System) }
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        BackBar(onBack = {})
        Card(label = stringResource(Res.string.sample_setting_group), padded = false) {
            SettingRow(stringResource(Res.string.sample_setting_opens), value = stringResource(Res.string.sample_setting_value), onClick = {})
            SettingRow(stringResource(Res.string.theme), divider = true, trailing = { ThemeToggle(theme, { theme = it }) })
            SettingRow(stringResource(Res.string.sample_setting_now), divider = true, chevron = false, onClick = {})
            SettingRow(stringResource(Res.string.sample_setting_danger), danger = true, divider = true, onClick = {})
        }
    }
}
