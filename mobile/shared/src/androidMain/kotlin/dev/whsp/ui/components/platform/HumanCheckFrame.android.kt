package dev.whsp.ui.components.platform

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewStartUpConfig
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicBoolean

/** A message from the page: `{"type":"token","token":"…"}`, `{"type":"expired"}` or `{"type":"error"}`. */
@Serializable
private class PageMessage(val type: String, val token: String? = null)

private val pageJson = Json { ignoreUnknownKeys = true }

// The name the page finds the app under (window.whspApp), and its messages' types, as web/src/routes/human-check/+page.svelte has them.
private const val BRIDGE = "whspApp"
private const val TOKEN = "token"
private const val EXPIRED = "expired"
private const val ERROR = "error"

// JavaScript and DOM storage are what Turnstile needs in a web view (Cloudflare's mobile guide); the page is the server's own, and
// it can reach the app only through the message listener, which answers only that origin's main frame.
@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun HumanCheckFrame(pageUrl: String, onEvent: (HumanCheckEvent) -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(onEvent)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                // Drawn in software: the widget is small, and a hardware-drawn web view sets up Chromium's own GPU context on its
                // first frame, which stalls every frame of the app meanwhile (seconds on an emulator).
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                val origin = originOf(pageUrl)
                if (origin == null || !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    latest(HumanCheckEvent.Failed)
                    return@apply
                }
                WebViewCompat.addWebMessageListener(this, BRIDGE, setOf(origin)) { _, message, _, isMainFrame, _ ->
                    if (isMainFrame) eventOf(message.data)?.let { latest(it) }
                }
                webViewClient = PageClient(pageUrl) { latest(HumanCheckEvent.Failed) }
                loadUrl(pageUrl)
            }
        },
        onRelease = { it.destroy() },
    )
}

/** Keeps the web view on the check: the page and Turnstile's own frames load, a link away from it doesn't. */
private class PageClient(private val pageUrl: String, private val onFailed: () -> Unit) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.isForMainFrame && request.url.toString() != pageUrl

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (!request.isForMainFrame) return
        log.w { "the human check's page didn't load: ${error.errorCode} ${error.description}" }
        onFailed()
    }
}

/** `scheme://host[:port]` of [url], as the message listener's rule takes it. */
private fun originOf(url: String): String? {
    val uri = Uri.parse(url)
    val scheme = uri.scheme ?: return null
    val host = uri.host ?: return null
    return if (uri.port == -1) "$scheme://$host" else "$scheme://$host:${uri.port}"
}

private fun eventOf(data: String?): HumanCheckEvent? {
    val message = try {
        pageJson.decodeFromString(PageMessage.serializer(), data ?: return null)
    } catch (e: SerializationException) {
        // Not the page's own message: ignored. The class alone, since the message would quote it (a Turnstile token, perhaps).
        log.i { "a message from the human check's page that isn't one of its own was ignored (${e::class.simpleName})" }
        return null
    } catch (e: IllegalArgumentException) {
        log.i { "a message from the human check's page that isn't one of its own was ignored (${e::class.simpleName})" }
        return null
    }
    return when (message.type) {
        TOKEN -> message.token?.takeIf { it.isNotEmpty() }?.let { HumanCheckEvent.Passed(it) }
        EXPIRED -> HumanCheckEvent.Expired
        ERROR -> HumanCheckEvent.Failed
        else -> null
    }
}

// Once per process: WebView's own start-up is once per process too.
private val webViewStarted = AtomicBoolean(false)

// Chromium's first start (loading the library, its first profile) takes a second or more on the main thread, mid-slide if it waits
// for the human check's frame. startUpWebView does the work that can move to a background thread there, and the rest in small UI
// thread tasks; on a WebView too old for that, it starts as before, so this is never worse than not asking.
@androidx.annotation.OptIn(markerClass = [WebViewCompat.ExperimentalAsyncStartUp::class])
@Composable
actual fun PrepareHumanCheck() {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        if (!webViewStarted.compareAndSet(false, true)) return@LaunchedEffect
        val config = WebViewStartUpConfig.Builder(Dispatchers.IO.asExecutor()).build()
        WebViewCompat.startUpWebView(context, config) { }
    }
}

private val log = WhspLog.logger(LogTag.UI)
