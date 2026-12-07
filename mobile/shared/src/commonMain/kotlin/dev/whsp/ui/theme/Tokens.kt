// Generated from design/tokens.json by scripts/sync-tokens.mjs. Do not edit by hand: change the JSON and run the script.
package dev.whsp.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** One theme's colours: `dark` or `light` in design/tokens.json, then its `priority` colours (prio1 to prio5). */
@Immutable
data class WhspColors(
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgElevated: Color,
    val bgSubtle: Color,
    val fgPrimary: Color,
    val fgMuted: Color,
    val fgQuiet: Color,
    val fgSubtle: Color,
    val border: Color,
    val borderStrong: Color,
    val accent: Color,
    val accentHover: Color,
    val accentFg: Color,
    val accentMuted: Color,
    val danger: Color,
    val warning: Color,
    val prio1: Color,
    val prio2: Color,
    val prio3: Color,
    val prio4: Color,
    val prio5: Color,
)

internal val DarkColors =
    WhspColors(
        bgCanvas = Color(0xFF030604),
        bgSurface = Color(0xFF09110C),
        bgElevated = Color(0xFF0F1B13),
        bgSubtle = Color(0xFF060B08),
        fgPrimary = Color(0xFFE8F0EA),
        fgMuted = Color(0xFF8CA192),
        fgQuiet = Color(0xFF74887A),
        fgSubtle = Color(0xFF5C7062),
        border = Color(0xFF182B1F),
        borderStrong = Color(0xFF274532),
        accent = Color(0xFF22D045),
        accentHover = Color(0xFF33E056),
        accentFg = Color(0xFF021206),
        accentMuted = Color(0xFF0D2B15),
        danger = Color(0xFFEF4444),
        warning = Color(0xFFF59E0B),
        prio1 = Color(0xFF5C7062),
        prio2 = Color(0xFF8CA192),
        prio3 = Color(0xFF22D045),
        prio4 = Color(0xFFF59E0B),
        prio5 = Color(0xFFEF4444),
    )

internal val LightColors =
    WhspColors(
        bgCanvas = Color(0xFFF3F6F3),
        bgSurface = Color(0xFFFFFFFF),
        bgElevated = Color(0xFFEBF0EC),
        bgSubtle = Color(0xFFE4EBE5),
        fgPrimary = Color(0xFF0A140D),
        fgMuted = Color(0xFF3F5245),
        fgQuiet = Color(0xFF516557),
        fgSubtle = Color(0xFF637869),
        border = Color(0xFFC5D3C8),
        borderStrong = Color(0xFF9AB09F),
        accent = Color(0xFF0B5E26),
        accentHover = Color(0xFF08471C),
        accentFg = Color(0xFFF5FAF6),
        accentMuted = Color(0xFFD9ECDF),
        danger = Color(0xFFB91C1C),
        warning = Color(0xFFB45309),
        prio1 = Color(0xFF637869),
        prio2 = Color(0xFF3F5245),
        prio3 = Color(0xFF0B5E26),
        prio4 = Color(0xFFB45309),
        prio5 = Color(0xFFB91C1C),
    )

/** `geometry`: square corners, the hairline border and the accent rule. */
object WhspGeometry {
    val radius: Dp = 0.dp
    val borderWidth: Dp = 1.dp
    val accentWidth: Dp = 2.dp
}

/** `spacing`, the web's spacing unit, in the steps the app uses: Tailwind's `p-3` is `three`. */
object WhspSpacing {
    val half: Dp = 2.dp
    val one: Dp = 4.dp
    val oneHalf: Dp = 6.dp
    val two: Dp = 8.dp
    val twoHalf: Dp = 10.dp
    val three: Dp = 12.dp
    val threeHalf: Dp = 14.dp
    val four: Dp = 16.dp
    val five: Dp = 20.dp
    val six: Dp = 24.dp
    val seven: Dp = 28.dp
    val eight: Dp = 32.dp
    val nine: Dp = 36.dp
    val ten: Dp = 40.dp
    val twelve: Dp = 48.dp
    val fourteen: Dp = 56.dp
    val sixteen: Dp = 64.dp
}

/** A step of the type scale: its size and line height. */
@Immutable
data class WhspTextStep(val size: TextUnit, val lineHeight: TextUnit)

/** `text`, the type scale: Tailwind's `text-sm` is `sm`, `text-2xl` is `xl2`. */
object WhspTextScale {
    val xs = WhspTextStep(12.sp, 16.sp)
    val sm = WhspTextStep(14.sp, 20.sp)
    val base = WhspTextStep(16.sp, 24.sp)
    val lg = WhspTextStep(18.sp, 28.sp)
    val xl = WhspTextStep(20.sp, 28.sp)
    val xl2 = WhspTextStep(24.sp, 32.sp)
    val xl3 = WhspTextStep(30.sp, 36.sp)
}

/** `leading`: line heights relative to the text's size. */
object WhspLeading {
    val relaxed: TextUnit = 1.625.em
}

/** `tracking`: letter spacing relative to the text's size. */
object WhspTracking {
    val tight: TextUnit = (-0.025).em
    val wide: TextUnit = 0.025.em
    val widest: TextUnit = 0.1.em
}

/** `fontWeight`. */
object WhspFontWeight {
    val normal = FontWeight(400)
    val medium = FontWeight(500)
    val semibold = FontWeight(600)
}
