package dev.whsp.ui.components.device

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.composeunstyled.Icon
import com.composeunstyled.Text
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.components.text.TagTone
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.theme.WhspTheme

// design/devices.html, `.drow`: a 36 px glyph square holding a 16 px icon, `px-4 py-3`, `gap-3`; this device's square at 40 %
// phosphor, as a topic's badge.
private val Glyph = 36.dp
private val GlyphIcon = 16.dp
private const val MINE_BORDER = 0.4f

/**
 * A device getting notifications, in the account's list (design/devices.html, `.drow`): its glyph (an install of the app, or a
 * [browser]'s globe), its [name], tagged [thisDevice] when it's this one, then [kind] (what it is and when it was added) and
 * [activity] (when it was last active), amber with a dashed glyph when [idle]. [onRemove], named [removeLabel], puts an × at the end;
 * this device never has one. Rows after the first draw a hairline above them ([divider]).
 */
@Composable
fun DeviceRow(
    name: String,
    kind: String,
    activity: String,
    browser: Boolean,
    modifier: Modifier = Modifier,
    thisDevice: String? = null,
    idle: Boolean = false,
    divider: Boolean = false,
    removeLabel: String = "",
    onRemove: (() -> Unit)? = null,
) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    val hairline = colors.border
    Row(
        modifier
            .fillMaxWidth()
            .then(if (divider) Modifier.drawBehind { drawLine(hairline, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) } else Modifier)
            .padding(horizontal = spacing.four, vertical = spacing.three),
        horizontalArrangement = Arrangement.spacedBy(spacing.three),
    ) {
        DeviceGlyph(browser = browser, mine = thisDevice != null, idle = idle)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.two),
                verticalArrangement = Arrangement.spacedBy(spacing.one),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, style = WhspTheme.type.small, color = colors.fgPrimary)
                if (thisDevice != null) Tag(thisDevice, tone = TagTone.Now)
            }
            Text(kind, style = WhspTheme.type.caption, color = colors.fgMuted)
            Text(activity, style = WhspTheme.type.caption, color = if (idle) colors.warning else colors.fgMuted)
        }
        if (onRemove != null && thisDevice == null) {
            IconButton(
                Lucide.X,
                label = removeLabel,
                onClick = onRemove,
                tint = colors.fgMuted,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
    }
}

/** The app's glyph or a browser's globe in a square: phosphor for this device, dashed when idle. */
@Composable
private fun DeviceGlyph(browser: Boolean, mine: Boolean, idle: Boolean) {
    val colors = WhspTheme.colors
    val box = when {
        mine -> Modifier.frame(colors.accent.copy(alpha = MINE_BORDER)).background(colors.accentMuted)
        idle -> Modifier.dashedFrame(colors.borderStrong)
        else -> Modifier.frame(colors.border).background(colors.bgElevated)
    }
    Box(Modifier.size(Glyph).then(box), contentAlignment = Alignment.Center) {
        Icon(
            if (browser) Lucide.Globe else Lucide.MonitorSmartphone,
            contentDescription = null,
            tint = if (mine) colors.accent else colors.fgMuted,
            modifier = Modifier.size(GlyphIcon),
        )
    }
}
