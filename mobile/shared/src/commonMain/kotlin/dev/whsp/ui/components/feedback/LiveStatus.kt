package dev.whsp.ui.components.feedback

import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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

// LiveStatus.svelte: an 8 px square, `gap-2`; the halo is `animate-ping` at 2 s, the waiting dot `animate-pulse` (2 s). The web's
// halo repeats; here it pings once, since an endless animation redraws the whole window every frame and keeps the app awake.
private val Dot = 8.dp
private const val CYCLE_MS = 2000
private const val HALO_ALPHA = 0.5f
private const val HALO_SCALE = 2f
private const val PULSE_LOW = 0.5f
private val PulseEasing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)

/**
 * The inbox's connection, read out when it changes (`LiveStatus.svelte`). Live: a steady phosphor dot whose halo pings once as
 * it connects, like a signal. Waiting: a still, dim dot and no words, while a quick (re)connect may still land. Connecting or
 * reconnecting: the dot itself pulses in warning. With less motion, all of them hold still.
 */
@Composable
fun LiveStatus(state: LiveState, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val still = rememberReducedMotion()
    val live = state == LiveState.Live
    val quiet = state == LiveState.Waiting
    // The halo's one ping, 0 to 1; it rests at 1, where it can't be seen, so nothing redraws once it's done.
    val ping = remember { Animatable(1f) }
    LaunchedEffect(live, still) {
        if (live && !still) {
            ping.snapTo(0f)
            ping.animateTo(1f, tween(CYCLE_MS, easing = LinearOutSlowInEasing))
        } else {
            ping.snapTo(1f)
        }
    }
    // Only the waiting dot pulses for as long as it shows, and not at all for a reader who asked for less.
    val pulse =
        if (still || live || quiet) {
            null
        } else {
            rememberInfiniteTransition(label = "live")
                .animateFloat(1f, PULSE_LOW, infiniteRepeatable(tween(CYCLE_MS / 2, easing = PulseEasing), RepeatMode.Reverse), label = "pulse")
        }
    Row(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
    ) {
        Box(Modifier.size(Dot)) {
            if (live) {
                if (!still) {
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
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = pulse?.value ?: 1f }
                        .background(if (quiet) colors.borderStrong else colors.warning),
                )
            }
        }
        val words = when (state) {
            LiveState.Live -> Res.string.live_live
            LiveState.Waiting -> null
            LiveState.Connecting -> Res.string.live_connecting
            LiveState.Reconnecting -> Res.string.live_reconnecting
        }
        if (words != null) Text(stringResource(words), style = WhspTheme.type.caption, color = colors.fgMuted)
    }
}
