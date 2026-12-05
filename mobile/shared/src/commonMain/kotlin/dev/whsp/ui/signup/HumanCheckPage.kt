package dev.whsp.ui.signup

/** The human check page at [url] in the theme showing, so its widget sits on the same surface as the card around it. */
internal fun humanCheckPage(url: String, dark: Boolean): String = "$url&$THEME=${if (dark) DARK else LIGHT}"

private const val THEME = "theme"
private const val DARK = "dark"
private const val LIGHT = "light"
