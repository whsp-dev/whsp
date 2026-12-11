package dev.whsp.client

import dev.whsp.core.WhspClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.engine.darwin.KtorNSURLSessionDelegate
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration

/**
 * On a session of our own, for its delegate queue: none given, so the system makes a serial one. Made on the main thread, Ktor's
 * own session gets a concurrent queue, where a WebSocket's "completed" can overtake its "closed, and why": the engine then drops
 * the close frame, and a refusal looks like a lost connection. Otherwise it's set up as Ktor's is: without cookies.
 */
actual fun whspHttpClient(client: WhspClient): HttpClient = HttpClient(Darwin) {
    engine {
        val configuration = NSURLSessionConfiguration.defaultSessionConfiguration().apply { setHTTPCookieStorage(null) }
        val delegate = KtorNSURLSessionDelegate()
        usePreconfiguredSession(NSURLSession.sessionWithConfiguration(configuration, delegate, delegateQueue = null), delegate)
    }
    configureWhsp(client)
}

/** The Darwin engine's message is the whole `NSError` dump; its localized description is the sentence a person needs. */
internal actual fun networkReason(e: Throwable): String? = (e as? DarwinHttpRequestException)?.origin?.localizedDescription ?: e.message
