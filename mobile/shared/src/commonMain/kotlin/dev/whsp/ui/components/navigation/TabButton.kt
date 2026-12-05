package dev.whsp.ui.components.navigation

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Tab
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.touchTarget
import dev.whsp.ui.theme.FocusRingIndication
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme

// ui/tabs: `px-3 py-1.5`, `gap-1.5`, a `size-3.5` icon.
private val TabIcon = 14.dp

@Composable
internal fun TabButton(tab: TabItem, selected: Boolean, onSelect: () -> Unit) {
    val colors = WhspTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val color = if (selected || hovered || pressed) colors.fgPrimary else colors.fgMuted
    Tab(
        key = tab.key,
        selected = selected,
        onSelected = onSelect,
        interactionSource = interaction,
        // The web's ring is inset on a tab (`ring-inset`), inside the tab strip.
        indication = FocusRingIndication(colors.accent, inset = true),
        contentColor = color,
        // `py-1.5` and a 2 px bottom border that's transparent until the tab is picked.
        contentPadding =
        PaddingValues(
            start = WhspTheme.spacing.three,
            end = WhspTheme.spacing.three,
            top = WhspTheme.spacing.oneHalf,
            bottom = WhspTheme.spacing.oneHalf + WhspGeometry.accentWidth,
        ),
        modifier =
        Modifier.touchTarget().drawBehind {
            if (selected) {
                val rule = WhspGeometry.accentWidth.toPx()
                drawRect(colors.accent, Offset(0f, size.height - rule), Size(size.width, rule))
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tab.icon != null) Icon(tab.icon, contentDescription = null, modifier = Modifier.size(TabIcon), tint = color)
            Text(tab.label, style = WhspTheme.type.caption, color = color, singleLine = true)
        }
    }
}
