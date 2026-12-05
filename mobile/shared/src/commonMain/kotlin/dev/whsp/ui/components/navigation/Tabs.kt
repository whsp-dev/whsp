package dev.whsp.ui.components.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.TabGroup
import com.composeunstyled.TabList
import com.composeunstyled.TabPanel

/**
 * The underline tabs (`ui/tabs`): muted until picked, then underlined in a 2 px phosphor rule, in the caption size the web's tabs
 * take from the text around them. [content] shows the selected tab's panel.
 */
@Composable
fun Tabs(tabs: List<TabItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, content: @Composable (String) -> Unit) {
    TabGroup(selectedTab = selected, tabs = tabs.map { it.key }, modifier = modifier) {
        TabList {
            tabs.forEach { tab -> TabButton(tab, tab.key == selected) { onSelect(tab.key) } }
        }
        TabPanel(key = selected) { content(selected) }
    }
}
