package dev.whsp.ui.components.device

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

/**
 * The device to replace when there's no room (design/devices.html, `.card.suggest`): a card under an amber rule, [label]led, holding
 * the device's [row] and one wide button, [replace] ("Replace Galaxy S21"), [busy] while it goes.
 */
@Composable
fun SuggestionCard(label: String, replace: String, onReplace: () -> Unit, modifier: Modifier = Modifier, busy: Boolean = false, row: @Composable () -> Unit) {
    Card(label = label, modifier = modifier, warning = true, padded = false) {
        row()
        Box(Modifier.fillMaxWidth().padding(start = WhspTheme.spacing.four, end = WhspTheme.spacing.four, bottom = WhspTheme.spacing.four)) {
            Button(replace, onClick = onReplace, icon = Lucide.Repeat, busy = busy, modifier = Modifier.fillMaxWidth())
        }
    }
}
