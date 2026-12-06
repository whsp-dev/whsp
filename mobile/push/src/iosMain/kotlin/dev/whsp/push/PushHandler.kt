package dev.whsp.push

import co.touchlab.kermit.Severity
import dev.whsp.client.AccountClient
import dev.whsp.client.LogTag
import dev.whsp.client.ServerUrl
import dev.whsp.client.WhspLog
import dev.whsp.client.whspHttpClient
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.RelayMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * What the Notification Service Extension calls from Swift (mobile/iosApp, WhspNotifications), as WhspPush's `PushHandler`: one
 * per extension, for the whsp server at [server] (the extension's Info.plist says which, as the app's does). Logs go to the
 * unified log, redacted (docs/MOBILE.md, Logging): from Debug in a [debug] build, else only warnings and errors.
 */
class PushHandler(server: String, debug: Boolean) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val reader: PushReader

    init {
        WhspLog.start(if (debug) Severity.Debug else Severity.Warn)
        val session = KeychainItem(KeychainItem.SESSION)
        val pushKeys = KeychainItem(KeychainItem.PUSH_KEYS)
        // The client is made only if a push needs the server: most never do.
        val api by lazy { AccountClient(whspHttpClient(), ServerUrl.parse(server)) }
        val fetch = object : PushFetch {
            override suspend fun newest(token: String, topicId: String): RelayMessage? = withTimeoutOrNull(FETCH_LIMIT) {
                api.history(token, limit = 1, topic = topicId).messages.firstOrNull()
            }

            override suspend fun vault(token: String): EncryptedVaultRecord? = withTimeoutOrNull(FETCH_LIMIT) { api.vault(token) }
        }
        reader = PushReader(session::read, pushKeys::read, fetch) { Clock.System.now().toEpochMilliseconds() }
    }

    /**
     * Reads the push whose encrypted body is [blob] and calls [completion] once, on a background thread, with what it says, or
     * with null when the placeholder should stay. The system gives an extension about 30 seconds; this takes at most [LIMIT].
     */
    fun handle(blob: String, completion: (PushNotice?) -> Unit) {
        scope.launch {
            val notice = try {
                withTimeoutOrNull(LIMIT) { reader.read(blob) }
            } catch (e: CancellationException) {
                // The extension ran out of time ([cancel]) and has shown the placeholder already.
                throw e
            } catch (
                // The Keychain's own failures above all: the placeholder stays, whatever went wrong.
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                log.w(e) { "a push wasn't read" }
                null
            }
            completion(notice)
        }
    }

    /** Stops what [handle] started: the system is about to show the placeholder itself. */
    fun cancel() = scope.coroutineContext.cancelChildren()

    private companion object {
        val log = WhspLog.logger(LogTag.PUSH)
        val LIMIT = 25.seconds
        val FETCH_LIMIT = 10.seconds
    }
}
