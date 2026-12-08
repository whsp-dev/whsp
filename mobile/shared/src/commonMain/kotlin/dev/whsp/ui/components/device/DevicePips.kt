package dev.whsp.ui.components.device

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspTheme

// design/devices.html: `.pips i`, 8 px squares 4 px apart.
private val Pip = 8.dp

/** Past this many places a count is words alone: no pips, no meter segments (design/devices.html, S3). */
internal const val PLACES_DRAWN_UP_TO = 20

/**
 * One square per place the server allows (design/devices.html, `.pips`): [taken] of [max] filled in phosphor, the rest a strong
 * hairline, all amber when none is left. Nothing with more than [PLACES_DRAWN_UP_TO] places. Decoration: the count beside it says it.
 */
@Composable
fun DevicePips(taken: Int, max: Int, modifier: Modifier = Modifier) {
    if (max > PLACES_DRAWN_UP_TO) return
    val colors = WhspTheme.colors
    val fill = if (taken >= max) colors.warning else colors.accent
    Row(modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.one)) {
        repeat(max) { place ->
            val on = place < taken
            Box(Modifier.size(Pip).frame(if (on) fill else colors.borderStrong).then(if (on) Modifier.background(fill) else Modifier))
        }
    }
}
