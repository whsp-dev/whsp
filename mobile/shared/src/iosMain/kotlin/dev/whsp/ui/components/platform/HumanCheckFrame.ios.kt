package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.UIKit.UIColor
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

// WebKit hands the page window.webkit.messageHandlers.whspApp, not window.whspApp, which is where the page looks (Android's name).
// This script gives the page that name, forwarding to WebKit's: the page stays as it is. Main frame only, before the page's own
// scripts run; the handler still checks every message's frame and origin, as the script runs in whatever the main frame shows.
private const val BRIDGE = "window.$HUMAN_CHECK_BRIDGE = { postMessage: (m) => webkit.messageHandlers.$HUMAN_CHECK_BRIDGE.postMessage(String(m)) };"

// JavaScript is on by default in WKWebView, and its default data store keeps cookies and storage between launches: what Turnstile
// needs in a web view (Cloudflare's mobile guide). The page is the server's own, and it can reach the app only through the message
// handler, which answers only that origin's main frame.
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun HumanCheckFrame(pageUrl: String, onEvent: (HumanCheckEvent) -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(onEvent)
    val origin = remember(pageUrl) { PageOrigin.of(pageUrl) }
    if (origin == null) {
        LaunchedEffect(pageUrl) { latest(HumanCheckEvent.Failed) }
        return
    }
    // WebKit holds its navigation delegate weakly, and its content controller holds the message handler: both live as long as the
    // frame does, here.
    val handler = remember(origin) { MessageHandler(origin) { latest(it) } }
    val navigation = remember(pageUrl) { PageNavigation(pageUrl) { latest(HumanCheckEvent.Failed) } }
    UIKitView(
        modifier = modifier,
        factory = {
            val controller = WKUserContentController().apply {
                addUserScript(WKUserScript(BRIDGE, WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, true))
                addScriptMessageHandler(handler, HUMAN_CHECK_BRIDGE)
            }
            val configuration = WKWebViewConfiguration().apply { userContentController = controller }
            WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = configuration).apply {
                navigationDelegate = navigation
                // Transparent, so the card the app puts it in shows through, as on Android.
                opaque = false
                backgroundColor = UIColor.clearColor
                scrollView.backgroundColor = UIColor.clearColor
                scrollView.bounces = false
                val url = NSURL.URLWithString(pageUrl)
                if (url == null) latest(HumanCheckEvent.Failed) else loadRequest(NSURLRequest.requestWithURL(url))
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.navigationDelegate = null
            // The content controller would keep the handler, and through it this frame's callback, as long as WebKit keeps it.
            view.configuration.userContentController.removeScriptMessageHandlerForName(HUMAN_CHECK_BRIDGE)
        },
        // The widget is tapped, never scrolled, so a touch goes straight to it rather than waiting to see if Compose wants it.
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative),
    )
}

/** `scheme://host[:port]` of the page, compared field by field with a message's [WKFrameInfo.securityOrigin]. */
private data class PageOrigin(val scheme: String, val host: String, val port: Long) {
    fun matches(frame: WKFrameInfo): Boolean {
        val origin = frame.securityOrigin
        return origin.protocol.lowercase() == scheme && origin.host.lowercase() == host && origin.port == port
    }

    companion object {
        fun of(url: String): PageOrigin? {
            val parsed = NSURL.URLWithString(url) ?: return null
            val scheme = parsed.scheme?.lowercase() ?: return null
            val host = parsed.host?.lowercase() ?: return null
            // WebKit gives 0 for a scheme's default port, whether or not the URL spells it out.
            val port = parsed.port?.longValue?.takeIf { it != DEFAULT_PORTS[scheme] } ?: 0L
            return PageOrigin(scheme, host, port)
        }
    }
}

/** Takes the page's messages from its own origin's main frame, and nothing from anywhere else. */
private class MessageHandler(private val origin: PageOrigin, private val onEvent: (HumanCheckEvent) -> Unit) :
    NSObject(),
    WKScriptMessageHandlerProtocol {
    override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
        val frame = didReceiveScriptMessage.frameInfo
        if (!frame.mainFrame || !origin.matches(frame)) {
            log.i { "a message from outside the human check's page was ignored" }
            return
        }
        humanCheckEventOf(didReceiveScriptMessage.body as? String)?.let(onEvent)
    }
}

/** Keeps the web view on the check: the page and Turnstile's own frames load, a link away from it doesn't. */
private class PageNavigation(private val pageUrl: String, private val onFailed: () -> Unit) :
    NSObject(),
    WKNavigationDelegateProtocol {
    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        // A frame of the page's own (Turnstile's iframe, about:blank, about:srcdoc) loads; the main frame stays on the page; a new
        // window (no target frame) never opens.
        val target = decidePolicyForNavigationAction.targetFrame
        val allowed = target != null && (!target.mainFrame || decidePolicyForNavigationAction.request.URL?.absoluteString == pageUrl)
        decisionHandler(if (allowed) WKNavigationActionPolicy.WKNavigationActionPolicyAllow else WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) = failed(withError)

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) = failed(withError)

    private fun failed(error: NSError) {
        // A navigation this delegate cancelled ends here too (NSURLErrorCancelled, or WebKit's "frame load interrupted"): not a failure.
        if (error.code == NSURL_ERROR_CANCELLED || error.code == WEBKIT_FRAME_LOAD_INTERRUPTED) return
        log.w { "the human check's page didn't load: ${error.domain} ${error.code}" }
        onFailed()
    }
}

private val DEFAULT_PORTS = mapOf("http" to 80L, "https" to 443L)

private const val NSURL_ERROR_CANCELLED = -999L

// WebKitErrorFrameLoadInterruptedByPolicyChange, in WebKitErrorDomain.
private const val WEBKIT_FRAME_LOAD_INTERRUPTED = 102L

// Nothing to start ahead: WebKit's processes start when the first web view is made, off the app's main thread.
@Composable
actual fun PrepareHumanCheck() = Unit

private val log = WhspLog.logger(LogTag.UI)
