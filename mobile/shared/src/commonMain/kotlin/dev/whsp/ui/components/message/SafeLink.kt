package dev.whsp.ui.components.message

/**
 * Only an http or https link is opened or shown as a link; anything else is shown as the text it is (the web's `safeLink`).
 */
fun isSafeLink(url: String): Boolean {
    val scheme = url.substringBefore(':', missingDelimiterValue = "").lowercase()
    return (scheme == "http" || scheme == "https") && url.length > scheme.length + "://".length && url.contains("://")
}
