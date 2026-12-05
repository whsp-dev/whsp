package dev.whsp.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontFamily
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.inter_regular
import dev.whsp.ui.resources.inter_semibold
import dev.whsp.ui.resources.jetbrains_mono_medium
import dev.whsp.ui.resources.jetbrains_mono_regular
import dev.whsp.ui.resources.jetbrains_mono_semibold
import org.jetbrains.compose.resources.Font

/**
 * The two families the web loads (design/tokens.json `fonts`), bundled: JetBrains Mono 2.304 for chrome, controls, keys and code,
 * Inter 4.1 for what people write (message titles and bodies) and for prose. Only the weights the web uses are shipped; their SIL
 * Open Font Licences are in composeResources/files/licences.
 */
@Immutable
class WhspFonts(val mono: FontFamily, val sans: FontFamily)

@Composable
internal fun rememberWhspFonts(): WhspFonts = WhspFonts(
    mono =
    FontFamily(
        Font(Res.font.jetbrains_mono_regular, WhspFontWeight.normal),
        Font(Res.font.jetbrains_mono_medium, WhspFontWeight.medium),
        Font(Res.font.jetbrains_mono_semibold, WhspFontWeight.semibold),
    ),
    sans =
    FontFamily(
        Font(Res.font.inter_regular, WhspFontWeight.normal),
        Font(Res.font.inter_semibold, WhspFontWeight.semibold),
    ),
)
