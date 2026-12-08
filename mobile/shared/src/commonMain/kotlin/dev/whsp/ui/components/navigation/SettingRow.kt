package dev.whsp.ui.components.navigation

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

// A row at least the 48 dp touch target tall, `px-4 py-3`, its chevron 16 px.
private val MinHeight = 48.dp
private val Chevron = 16.dp
private val UnreadSquare = 6.dp

/**
 * One setting in a list (docs/MOBILE.md, Settings): its [label] with an optional [detail] line under it, its [value] at the end
 * in muted type, and a chevron when it opens something ([onClick]; no [chevron] for a row that acts at once, such as Lock).
 * [trailing] puts a control there instead, such as the theme toggle; [danger] colours the label for what can't be undone. Rows
 * after the first in a card draw a hairline above them ([divider]); a pressed row takes the subtle background. [unread] puts the
 * message row's phosphor square before the value, and is what a screen reader says of it (What's new, until opened). [valueLead]
 * draws something before the value, such as the pips of the device count.
 */
@Composable
fun SettingRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    detail: String? = null,
    danger: Boolean = false,
    divider: Boolean = false,
    chevron: Boolean = true,
    unread: String? = null,
    valueLead: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hairline = colors.border
    Row(
        modifier =
        modifier
            .fillMaxWidth()
            .heightIn(min = MinHeight)
            .then(
                if (divider) {
                    Modifier.drawBehind { drawLine(hairline, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
                } else {
                    Modifier
                },
            ).background(if (pressed) colors.bgSubtle else colors.bgSurface)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            ).padding(horizontal = spacing.four, vertical = spacing.three),
        horizontalArrangement = Arrangement.spacedBy(spacing.three),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.one)) {
            Text(label, style = WhspTheme.type.small, color = if (danger) colors.danger else colors.fgPrimary)
            if (detail != null) Text(detail, style = WhspTheme.type.caption, color = colors.fgMuted)
        }
        if (unread != null) Box(Modifier.size(UnreadSquare).background(colors.accent).semantics { stateDescription = unread })
        valueLead?.invoke()
        if (value != null) {
            Text(
                value,
                style = WhspTheme.type.caption,
                color = colors.fgMuted,
                textAlign = TextAlign.End,
                singleLine = true,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            trailing != null -> trailing()
            onClick != null && chevron -> Icon(Lucide.ChevronRight, contentDescription = null, tint = colors.fgSubtle, modifier = Modifier.size(Chevron))
        }
    }
}
