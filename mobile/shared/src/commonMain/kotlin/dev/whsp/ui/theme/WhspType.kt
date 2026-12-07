package dev.whsp.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em

// CSS puts half the leading above a line and half below, and never trims it; this is the same.
private val CssLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

// JetBrains Mono's ligatures off, as the web does in code, kbd, pre and samp: `--pub` must read as two hyphens.
private const val NO_LIGATURES = "liga 0, calt 0"

private fun style(family: FontFamily, step: WhspTextStep) =
    TextStyle(fontFamily = family, fontSize = step.size, lineHeight = step.lineHeight, lineHeightStyle = CssLineHeight)

/**
 * The type styles, each named for what it's for and matching a look the web uses (design/LANGUAGE.md, Type). Colours are left to
 * the component, which takes them from [WhspTheme.colors].
 */
@Immutable
class WhspType internal constructor(val fonts: WhspFonts) {
    /** The page's own text: mono at the base size, as the web's `body`. */
    val body: TextStyle = style(fonts.mono, WhspTextScale.base)

    /** Most text in controls and lists: mono `text-sm`. */
    val small: TextStyle = style(fonts.mono, WhspTextScale.sm)

    /** Small print in the product's voice: meta lines, steps, times, counts, statuses (`text-xs`); never a sentence of help. */
    val caption: TextStyle = style(fonts.mono, WhspTextScale.xs)

    /** A field's label: `text-xs font-medium tracking-wide leading-none`. */
    val label: TextStyle =
        style(fonts.mono, WhspTextScale.xs)
            .copy(fontWeight = WhspFontWeight.medium, letterSpacing = WhspTracking.wide, lineHeight = 1.em)

    /** A section label shown in capitals (`text-xs tracking-widest uppercase`); the caller upper-cases the text. */
    val overline: TextStyle = style(fonts.mono, WhspTextScale.xs).copy(letterSpacing = WhspTracking.widest)

    /** A button's text (`text-sm font-medium tracking-wide`). */
    val button: TextStyle =
        style(fonts.mono, WhspTextScale.sm).copy(fontWeight = WhspFontWeight.medium, letterSpacing = WhspTracking.wide)

    /** A small button's (`size="sm"`: 0.8rem) and an extra-small one's (`size="xs"`: `text-xs`). */
    val buttonSmall: TextStyle =
        button.copy(
            fontSize = WhspTextScale.base.size * SMALL_BUTTON_REM,
            lineHeight = (WhspTextScale.sm.lineHeight.value / WhspTextScale.sm.size.value).em,
        )
    val buttonXs: TextStyle = style(fonts.mono, WhspTextScale.xs).copy(fontWeight = WhspFontWeight.medium, letterSpacing = WhspTracking.wide)

    /** A page's heading (`PageHeading`: `text-2xl font-semibold tracking-tight`, the phone's size). */
    val heading: TextStyle =
        style(fonts.mono, WhspTextScale.xl2).copy(
            fontWeight = WhspFontWeight.semibold,
            letterSpacing = WhspTracking.tight,
            hyphens = Hyphens.Auto,
        )

    /** A card's name (`text-base font-semibold`). */
    val title: TextStyle = style(fonts.mono, WhspTextScale.base).copy(fontWeight = WhspFontWeight.semibold)

    /** A short line that leads a block, as an empty state's or a dialog's (`text-sm font-semibold`). */
    val strong: TextStyle = small.copy(fontWeight = WhspFontWeight.semibold)

    /** Prose under a heading (`font-sans text-sm leading-relaxed`). */
    val prose: TextStyle = style(fonts.sans, WhspTextScale.sm).copy(lineHeight = WhspLeading.relaxed)

    /** Sentences in a component: alerts, empty states, dialog text (`font-sans text-sm`). */
    val sentence: TextStyle = style(fonts.sans, WhspTextScale.sm)

    /**
     * Small print that is a sentence of help, under what it explains: a field's hint, the end of a list, the sealed note
     * (`font-sans text-xs`). The product's own statuses and meta stay in [caption].
     */
    val note: TextStyle = style(fonts.sans, WhspTextScale.xs)

    /** A message's title, as its sender wrote it (`font-sans text-sm font-semibold`). */
    val messageTitle: TextStyle = sentence.copy(fontWeight = WhspFontWeight.semibold)

    /** A message's body (`font-sans text-sm`). */
    val messageBody: TextStyle = sentence

    /** A key or id in a well (`KeyField`: `text-xs`), without ligatures. */
    val key: TextStyle = caption.copy(fontFeatureSettings = NO_LIGATURES)

    /** Commands in a `CodeBlock` (`text-xs leading-relaxed`), without ligatures. */
    val code: TextStyle = key.copy(lineHeight = WhspLeading.relaxed)

    private companion object {
        // shadcn's small button sets its text at 0.8rem, between text-xs and text-sm, and keeps text-sm's line height.
        const val SMALL_BUTTON_REM = 0.8f
    }
}
