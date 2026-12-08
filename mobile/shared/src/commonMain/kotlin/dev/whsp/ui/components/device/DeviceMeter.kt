package dev.whsp.ui.components.device

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.theme.WhspTheme

// The password meter's segments: `h-1`, 4 px apart.
private val Segment = 4.dp

/**
 * How many of the account's places are taken, over the device list (design/devices.html, `.meter`): a segment per place, [taken]
 * of [max] filled, amber when full; then [count] ("2 of 3 devices") and [state] ("1 free", "full"). With no limit ([max] null) or
 * more than [PLACES_DRAWN_UP_TO] places, the words alone.
 */
@Composable
fun DeviceMeter(taken: Int, max: Int?, count: String, state: String, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val spacing = WhspTheme.spacing
    val fill = if (max != null && taken >= max) colors.warning else colors.accent
    Column(
        modifier.fillMaxWidth().padding(horizontal = spacing.four, vertical = spacing.three),
        verticalArrangement = Arrangement.spacedBy(spacing.two),
    ) {
        if (max != null && max <= PLACES_DRAWN_UP_TO) {
            Row(
                Modifier.fillMaxWidth().semantics { progressBarRangeInfo = ProgressBarRangeInfo(taken.toFloat(), 0f..max.toFloat(), max) },
                horizontalArrangement = Arrangement.spacedBy(spacing.one),
            ) {
                repeat(max) { place -> Box(Modifier.weight(1f).height(Segment).background(if (place < taken) fill else colors.border)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(count, style = WhspTheme.type.caption, color = colors.fgPrimary)
            Text(state, style = WhspTheme.type.caption, color = colors.fgMuted)
        }
    }
}
