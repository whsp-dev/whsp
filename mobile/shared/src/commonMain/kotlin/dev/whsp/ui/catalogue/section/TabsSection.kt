package dev.whsp.ui.catalogue.section

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.composeunstyled.Text
import dev.whsp.ui.components.navigation.TabItem
import dev.whsp.ui.components.navigation.Tabs
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_tab_browser
import dev.whsp.ui.resources.sample_tab_browser_panel
import dev.whsp.ui.resources.sample_tab_terminal
import dev.whsp.ui.resources.sample_tab_terminal_panel
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** The tabs of the tabs demo. */
private enum class DemoTab { Terminal, Browser }

@Composable
internal fun TabsDemo() {
    var tab by remember { mutableStateOf(DemoTab.Terminal) }
    Tabs(
        tabs =
        listOf(
            TabItem(DemoTab.Terminal.name, stringResource(Res.string.sample_tab_terminal), Lucide.Terminal),
            TabItem(DemoTab.Browser.name, stringResource(Res.string.sample_tab_browser), Lucide.Send),
        ),
        selected = tab.name,
        onSelect = { tab = DemoTab.valueOf(it) },
    ) { key ->
        Text(
            stringResource(if (key == DemoTab.Terminal.name) Res.string.sample_tab_terminal_panel else Res.string.sample_tab_browser_panel),
            style = WhspTheme.type.sentence,
            color = WhspTheme.colors.fgMuted,
        )
    }
}
