package dev.whsp.app

import android.content.Context
import android.os.Build
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.installations.FirebaseInstallations
import com.google.firebase.messaging.FirebaseMessaging
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.core.DeviceRegistration
import dev.whsp.data.PushService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * [PushService] on FCM, by Firebase installation id (the manifest turns that mode on; registration tokens are deprecated): the
 * install registers with FCM, and its installation id is the address the server sends to (docs/PROTOCOL.md §4, Push). A build
 * without Firebase's settings (build.gradle.kts) has no Firebase app, so no address.
 */
class FirebasePushService(private val context: Context) : PushService {
    override val platform: String = DeviceRegistration.PLATFORM_ANDROID

    override val deviceName: String = Build.MODEL

    override suspend fun register(): String? {
        val messaging = messaging() ?: return null.also { log.i { "no Firebase settings in this build: no push" } }
        if (!messaging.register().succeeded(REGISTERING)) return null
        // The installation id is the push address: logged never, only that there is one.
        return FirebaseInstallations.getInstance().id.awaitOrNull(READING_ID)
    }

    override suspend fun unregister() {
        messaging()?.unregister()?.succeeded(UNREGISTERING)
    }

    private fun messaging(): FirebaseMessaging? = if (FirebaseApp.getApps(context).isEmpty()) null else FirebaseMessaging.getInstance()
}

private val log = WhspLog.logger(LogTag.PUSH)

// What each Play services task does, for its log line.
private const val REGISTERING = "registering with FCM"
private const val READING_ID = "reading the installation id"
private const val UNREGISTERING = "unregistering from FCM"

/** Whether the task succeeded; false when it failed (no Google Play services, no connection): push simply isn't there then. */
private suspend fun Task<*>.succeeded(doing: String): Boolean = await(doing) { it.isSuccessful } == true

/** The task's result, or null when it failed. */
private suspend fun <T> Task<T>.awaitOrNull(doing: String): T? = await(doing) { if (it.isSuccessful) it.result else null }

/** The task's outcome read by [read], or null; a failed task is logged as [doing] failing, with Play services' exception. */
private suspend fun <T, R> Task<T>.await(doing: String, read: (Task<T>) -> R?): R? = try {
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (!task.isSuccessful) log.w(task.exception) { "$doing failed" }
            continuation.resume(read(task))
        }
    }
} catch (
    // Whatever Play services throws while the task runs means the same: no push now.
    @Suppress("TooGenericExceptionCaught") e: Exception,
) {
    if (e is CancellationException) throw e
    log.w(e) { "$doing failed" }
    null
}
