package dev.whsp.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.composeunstyled.LocalContentColor
import com.composeunstyled.LocalTextStyle

private val LocalWhspColors = staticCompositionLocalOf { DarkColors }
private val LocalWhspType = staticCompositionLocalOf<WhspType?> { null }
private val LocalWhspDark = staticCompositionLocalOf { true }

/**
 * whsp's "Precision Terminal" look (design/LANGUAGE.md): the colours of [dark] or paper light, the bundled fonts and the type
 * styles, with compose-unstyled's content colour and text style set to the body's. Every component reads its looks from here.
 */
@Composable
fun WhspTheme(choice: ThemeChoice = ThemeChoice.System, content: @Composable () -> Unit) {
    val dark = choice.isDark()
    val colors = if (dark) DarkColors else LightColors
    val fonts = rememberWhspFonts()
    val type = remember(fonts) { WhspType(fonts) }
    CompositionLocalProvider(
        LocalWhspColors provides colors,
        LocalWhspType provides type,
        LocalWhspDark provides dark,
        LocalContentColor provides colors.fgPrimary,
        LocalTextStyle provides type.body,
        LocalIndication provides FocusRingIndication(colors.accent),
        content = content,
    )
}

/** Whether this choice shows the dark theme now: the system's setting for [ThemeChoice.System], followed as it changes. */
@Composable
@ReadOnlyComposable
fun ThemeChoice.isDark(): Boolean = when (this) {
    ThemeChoice.System -> isSystemInDarkTheme()
    ThemeChoice.Light -> false
    ThemeChoice.Dark -> true
}

/** The current theme's values, inside [WhspTheme]. */
object WhspTheme {
    val colors: WhspColors
        @Composable @ReadOnlyComposable
        get() = LocalWhspColors.current

    val type: WhspType
        @Composable @ReadOnlyComposable
        get() = checkNotNull(LocalWhspType.current) { "WhspTheme.type is read outside WhspTheme" }

    /** Whether the dark theme is showing, for the few looks that differ by more than a colour. */
    val isDark: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalWhspDark.current

    val spacing: WhspSpacing get() = WhspSpacing
    val geometry: WhspGeometry get() = WhspGeometry
}
