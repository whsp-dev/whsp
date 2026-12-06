package dev.whsp.app

import android.annotation.SuppressLint
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.data.PushRegistrar
import dev.whsp.data.PushWake
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.inject
import kotlin.time.Duration.Companion.seconds

/**
 * FCM's way in (docs/PROTOCOL.md §4, Push): a wake-up, `{"t":"sync"}`, syncs and notifies ([PushWake]); this install's
 * installation id, which FCM gives after registering and on its own syncs, is registered with the server when new ([PushRegistrar]). FCM runs each on a worker thread of its own and gives it about 10 seconds, so each waits there, within that.
 */
// Lint's check predates installation ids: onRegistered replaces the deprecated onNewToken, which this mode never calls.
@SuppressLint("MissingFirebaseInstanceTokenRefresh")
class WhspMessagingService : FirebaseMessagingService() {
    private val wake: PushWake by inject()
    private val registrar: PushRegistrar by inject()

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data[KIND] != SYNC) return
        // Out of time, FCM may stop the process: the next wake-up or launch syncs from the same cursor.
        runBlocking { withTimeoutOrNull(LIMIT) { wake.wake() } } ?: log.w { "a wake-up didn't finish within $LIMIT" }
    }

    override fun onRegistered(installationId: String) {
        // Out of time, the next start registers it: the address is kept by FCM.
        runBlocking { withTimeoutOrNull(LIMIT) { registrar.addressSeen(installationId) } }
            ?: log.w { "registering a new push address didn't finish within $LIMIT" }
    }

    private companion object {
        const val KIND = "t"
        const val SYNC = "sync"
        val LIMIT = 9.seconds
        val log = WhspLog.logger(LogTag.PUSH)
    }
}
