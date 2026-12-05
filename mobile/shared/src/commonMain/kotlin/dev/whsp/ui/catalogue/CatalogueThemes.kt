package dev.whsp.ui.catalogue

import dev.whsp.ui.theme.ThemeChoice

/** Which themes the catalogue shows each section in: both at once, or one. */
enum class CatalogueThemes(val shown: List<ThemeChoice>) {
    Both(listOf(ThemeChoice.Dark, ThemeChoice.Light)),
    Dark(listOf(ThemeChoice.Dark)),
    Light(listOf(ThemeChoice.Light)),
}
