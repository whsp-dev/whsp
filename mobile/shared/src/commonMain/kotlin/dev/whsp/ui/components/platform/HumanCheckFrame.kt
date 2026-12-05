package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Cloudflare Turnstile, which has no native library: the server's own `/human-check` page ([pageUrl], web/src/routes/human-check)
 * runs the widget in a web view and hands each [HumanCheckEvent] to [onEvent]. Only the page's own origin can talk to the app. A
 * new pass after a refused sign-up needs a new frame (a `key`), as a pass works once.
 */
@Composable
expect fun HumanCheckFrame(pageUrl: String, onEvent: (HumanCheckEvent) -> Unit, modifier: Modifier = Modifier)

/**
 * Starts the web engine the human check runs in, off the main thread, once per process: its first start otherwise stalls the
 * screen it appears on. Call it where sign-up is a tap away.
 */
@Composable
expect fun PrepareHumanCheck()
