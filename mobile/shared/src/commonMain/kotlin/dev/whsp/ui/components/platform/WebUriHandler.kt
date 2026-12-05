package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.UriHandler

/**
 * Opens a web page over the app: a Custom Tab on Android, so the web's pages (recovery, the legal pages, a message's link) open in
 * the person's browser without leaving the app. The app provides it as `LocalUriHandler`, so every link goes through it. Only
 * http and https links are passed to it (`isSafeLink`).
 */
@Composable
expect fun rememberWebUriHandler(): UriHandler
