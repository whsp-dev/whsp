package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.uikit.LocalUIViewController
import platform.Foundation.NSURL
import platform.SafariServices.SFSafariViewController
import platform.UIKit.UIViewController

@Composable
actual fun rememberWebUriHandler(): UriHandler {
    val controller = LocalUIViewController.current
    val fallback = LocalUriHandler.current
    return remember(controller, fallback) { SafariUriHandler(controller, fallback) }
}

/** A Safari view over the app, the twin of Android's Custom Tab; a link it can't show (not http or https) goes to [fallback]. */
private class SafariUriHandler(private val controller: UIViewController, private val fallback: UriHandler) : UriHandler {
    override fun openUri(uri: String) {
        val url = NSURL.URLWithString(uri)
        if (url == null || url.scheme?.lowercase() !in WEB) {
            fallback.openUri(uri)
            return
        }
        controller.presentViewController(SFSafariViewController(uRL = url), animated = true, completion = null)
    }
}

private val WEB = setOf("http", "https")
