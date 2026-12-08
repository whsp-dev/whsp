package dev.whsp.ui.components.selection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.field.FieldHint
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspFontWeight
import dev.whsp.ui.theme.WhspTheme

// ChoiceCards.svelte: the radio's box is 1em of the card's `text-sm` (14 px), its phosphor square 0.43em; the icon 1em too.
private val Radio = 14.dp
private val RadioDot = 6.dp
private val GlyphSize = 14.dp

// The radio's box sits on the label's first line: (line height − 1em) / 2 down, as the web's `mt-[calc((1lh-1em)/2)]`.
private val RadioTop = 3.dp
private const val DISABLED = 0.5f

// ChoiceCards.svelte's `sm:grid-cols-2`: side by side once the window is 640 wide, stacked below.
private val SideBySideFrom = 640.dp

/**
 * One answer out of a few equal ones (`ChoiceCards.svelte`): [legend] names the group, as a field's label does, then a card for
 * each of [options], side by side and as tall as each other in a window 640 wide or more, stacked below, with its square radio, its icon and label, and its description; then [hint], help for the whole
 * choice. The picked one is on the elevated surface in a strong frame, with a phosphor square in its radio and its icon in
 * phosphor, as a selected row; nothing is framed as the better choice. The cards are a radio group, so a screen reader names it
 * and says which is picked.
 */
@Composable
fun <T> ChoiceCards(
    legend: String,
    options: List<ChoiceOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
) {
    val spacing = WhspTheme.spacing
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.oneHalf)) {
        Column(
            Modifier.alpha(if (enabled) 1f else DISABLED),
            verticalArrangement = Arrangement.spacedBy(spacing.two),
        ) {
            Text(legend, style = WhspTheme.type.label, color = WhspTheme.colors.fgMuted)
            val group = Modifier.fillMaxWidth().semantics { contentDescription = legend }.selectableGroup()
            val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
            if (window >= SideBySideFrom) {
                Row(group.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing.two)) {
                    options.forEach { option ->
                        val card = Modifier.weight(1f).fillMaxHeight()
                        ChoiceCard(option, picked = option.value == selected, enabled = enabled, onClick = { onSelect(option.value) }, modifier = card)
                    }
                }
            } else {
                Column(group, verticalArrangement = Arrangement.spacedBy(spacing.two)) {
                    options.forEach { option ->
                        ChoiceCard(option, picked = option.value == selected, enabled = enabled, onClick = { onSelect(option.value) })
                    }
                }
            }
        }
        if (hint != null) FieldHint(hint)
    }
}

/** One card of [ChoiceCards]: the radio, then the icon and label over the description. */
@Composable
private fun <T> ChoiceCard(option: ChoiceOption<T>, picked: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    Row(
        modifier
            .fillMaxWidth()
            .frame(if (picked) colors.borderStrong else colors.border)
            .background(if (picked) colors.bgElevated else colors.bgSubtle)
            .selectable(selected = picked, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = spacing.three, vertical = spacing.twoHalf),
        horizontalArrangement = Arrangement.spacedBy(spacing.twoHalf),
    ) {
        Box(Modifier.padding(top = RadioTop).size(Radio).frame(colors.borderStrong), contentAlignment = Alignment.Center) {
            if (picked) Box(Modifier.size(RadioDot).background(colors.accent))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.one)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.oneHalf)) {
                Icon(option.icon, contentDescription = null, tint = if (picked) colors.accent else colors.fgMuted, modifier = Modifier.size(GlyphSize))
                Text(option.label, style = WhspTheme.type.small.copy(fontWeight = WhspFontWeight.medium), color = colors.fgPrimary)
            }
            Text(option.description, style = WhspTheme.type.note, color = colors.fgMuted)
        }
    }
}
