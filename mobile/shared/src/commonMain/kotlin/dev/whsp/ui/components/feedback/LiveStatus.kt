package dev.whsp.ui.components.feedback

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.platform.rememberReducedMotion
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.live_connecting
import dev.whsp.ui.resources.live_live
import dev.whsp.ui.resources.live_reconnecting
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

// LiveStatus.svelte: an 8 px square, `gap-2`; the halo is `animate-ping` at 2 s, the waiting dot `animate-pulse` (2 s).
private val Dot = 8.dp
private const val CYCLE_MS = 2000
private const val HALO_ALPHA = 0.5f
private const val HALO_SCALE = 2f
private const val PULSE_LOW = 0.5f
private val PulseEasing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)

/**
 * The inbox's connection, read out when it changes (`LiveStatus.svelte`). Live: a steady phosphor dot with a slow halo, like a
 * signal. Connecting or reconnecting: the dot itself pulses in warning. With less motion, both hold still.
 */
@Composable
fun LiveStatus(state: LiveState, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val still = rememberReducedMotion()
    // Only what's shown moves, and nothing at all for a reader who asked for less.
    val transition = if (still) null else rememberInfiniteTransition(label = "live")
    val ping = transition?.animateFloat(0f, 1f, infiniteRepeatable(tween(CYCLE_MS, easing = LinearOutSlowInEasing)), label = "ping")
    val pulse =
        transition?.animateFloat(1f, PULSE_LOW, infiniteRepeatable(tween(CYCLE_MS / 2, easing = PulseEasing), RepeatMode.Reverse), label = "pulse")
    Row(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
    ) {
        Box(Modifier.size(Dot)) {
            if (state == LiveState.Live) {
                if (ping != null) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                scaleX = 1f + (HALO_SCALE - 1f) * ping.value
                                scaleY = scaleX
                                alpha = HALO_ALPHA * (1f - ping.value)
                            }.background(colors.accent),
                    )
                }
                Box(Modifier.matchParentSize().background(colors.accent))
            } else {
                Box(Modifier.matchParentSize().graphicsLayer { alpha = pulse?.value ?: 1f }.background(colors.warning))
            }
        }
        Text(
            stringResource(
                when (state) {
                    LiveState.Live -> Res.string.live_live
                    LiveState.Connecting -> Res.string.live_connecting
                    LiveState.Reconnecting -> Res.string.live_reconnecting
                },
            ),
            style = WhspTheme.type.caption,
            color = colors.fgMuted,
            singleLine = true,
        )
    }
}
