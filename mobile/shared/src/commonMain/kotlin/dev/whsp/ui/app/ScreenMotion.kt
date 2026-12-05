package dev.whsp.ui.app

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

// Android's own activity transitions (frameworks/base core/res/res/anim/activity_{open,close}_{enter,exit}.xml): the screens
// slide 96 dp over 450 ms on fast_out_extra_slow_in, and the one on top fades in or out in 83 ms. The app moves as the system does.
private const val SLIDE_MS = 450
private const val FADE_MS = 83
private const val OPEN_FADE_DELAY_MS = 50
private const val CLOSE_FADE_DELAY_MS = 35
private val Shift = 96.dp

// @interpolator/fast_out_extra_slow_in: "M 0,0 C 0.05, 0, 0.133333, 0.06, 0.166666, 0.4 C 0.208333, 0.82, 0.25, 1, 1, 1".
@Suppress("MagicNumber")
private val FastOutExtraSlowIn = PathEasing(
    Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
        cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
    },
)

private fun <T> slide() = tween<T>(SLIDE_MS, easing = FastOutExtraSlowIn)

/** A screen opens: it slides in from the end and fades in over the one it covers, which slides back a little. */
internal fun Density.openScreen(): ContentTransform {
    val shift = Shift.roundToPx()
    return (slideInHorizontally(slide()) { shift } + fadeIn(tween(FADE_MS, OPEN_FADE_DELAY_MS, LinearEasing)))
        .togetherWith(slideOutHorizontally(slide()) { -shift })
}

/** Back: the screen on top slides toward the end and fades out, uncovering the one under it as it slides back in. */
internal fun Density.closeScreen(): ContentTransform {
    val shift = Shift.roundToPx()
    return slideInHorizontally(slide()) { -shift }
        .togetherWith(slideOutHorizontally(slide()) { shift } + fadeOut(tween(FADE_MS, CLOSE_FADE_DELAY_MS, LinearEasing)))
        .apply { targetContentZIndex = -1f }
}

// Between the parts of the app (signed out, the recovery key, signed in): one fades out quickly and the next fades in, as a
// fade-through does, since neither is "back" from the other.
private const val FADE_OUT_MS = 90
private const val FADE_IN_MS = 210

internal fun switchPart(): ContentTransform =
    fadeIn(tween(FADE_IN_MS, FADE_OUT_MS, LinearEasing)).togetherWith(fadeOut(tween(FADE_OUT_MS, easing = LinearEasing)))
