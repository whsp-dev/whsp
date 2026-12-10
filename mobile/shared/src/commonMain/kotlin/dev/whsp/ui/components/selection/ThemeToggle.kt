package dev.whsp.ui.components.selection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.theme
import dev.whsp.ui.resources.theme_dark
import dev.whsp.ui.resources.theme_light
import dev.whsp.ui.resources.theme_system
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// ThemeToggle.svelte: three 30 px cells in a hairline box (32 with it, the small button's height), each a 14 px icon.
private val Cell = 30.dp
private val CellIcon = 14.dp

/**
 * System, light or dark as three radios in one hairline box (`ThemeToggle.svelte`): muted until picked, then the elevated
 * background and the primary colour.
 */
@Composable
fun ThemeToggle(choice: ThemeChoice, onChoice: (ThemeChoice) -> Unit, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val groupName = stringResource(Res.string.theme)
    Row(
        modifier
            .semantics { contentDescription = groupName }
            .selectableGroup()
            .frame(colors.border),
    ) {
        ThemeChoice.entries.forEach { option ->
            val picked = option == choice
            val optionName =
                stringResource(
                    when (option) {
                        ThemeChoice.System -> Res.string.theme_system
                        ThemeChoice.Light -> Res.string.theme_light
                        ThemeChoice.Dark -> Res.string.theme_dark
                    },
                )
            Box(
                modifier =
                Modifier
                    .size(Cell)
                    .background(if (picked) colors.bgElevated else colors.bgCanvas.copy(alpha = 0f))
                    .selectable(selected = picked, role = Role.RadioButton, onClick = { onChoice(option) })
                    .semantics { contentDescription = optionName },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector =
                    when (option) {
                        ThemeChoice.System -> Lucide.Monitor
                        ThemeChoice.Light -> Lucide.Sun
                        ThemeChoice.Dark -> Lucide.Moon
                    },
                    contentDescription = null,
                    tint = if (picked) colors.fgPrimary else colors.fgMuted,
                    modifier = Modifier.size(CellIcon),
                )
            }
        }
    }
}
