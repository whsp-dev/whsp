package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler

// iOS is declared, not developed (docs/MOBILE.md, decision 7): Compose's own handler, until the app has a Safari view.
@Composable
actual fun rememberWebUriHandler(): UriHandler = LocalUriHandler.current
