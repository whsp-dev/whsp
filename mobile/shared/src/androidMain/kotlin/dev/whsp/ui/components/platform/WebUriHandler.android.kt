package dev.whsp.ui.components.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.UriHandler
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog

@Composable
actual fun rememberWebUriHandler(): UriHandler {
    val context = LocalContext.current
    return remember(context) { CustomTabsUriHandler(context) }
}

/** A Custom Tab where a browser offers one; otherwise whatever opens the link. */
private class CustomTabsUriHandler(private val context: Context) : UriHandler {
    override fun openUri(uri: String) {
        val parsed = Uri.parse(uri)
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, parsed)
        } catch (_: ActivityNotFoundException) {
            // No browser offers Custom Tabs: whatever opens the link, below.
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, parsed).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                // Nothing on the phone opens web pages: the tap does nothing.
                log.w(e) { "nothing on this phone opens a web page" }
            }
        }
    }
}

private val log = WhspLog.logger(LogTag.UI)
