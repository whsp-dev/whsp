package dev.whsp.app

import android.content.Context
import android.os.Build
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.installations.FirebaseInstallations
import com.google.firebase.messaging.FirebaseMessaging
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
        val messaging = messaging() ?: return null
        if (!messaging.register().succeeded()) return null
        return FirebaseInstallations.getInstance().id.awaitOrNull()
    }

    override suspend fun unregister() {
        messaging()?.unregister()?.succeeded()
    }

    private fun messaging(): FirebaseMessaging? = if (FirebaseApp.getApps(context).isEmpty()) null else FirebaseMessaging.getInstance()
}

/** Whether the task succeeded; false when it failed (no Google Play services, no connection): push simply isn't there then. */
private suspend fun Task<*>.succeeded(): Boolean = await { it.isSuccessful } == true

/** The task's result, or null when it failed. */
private suspend fun <T> Task<T>.awaitOrNull(): T? = await { if (it.isSuccessful) it.result else null }

private suspend fun <T, R> Task<T>.await(read: (Task<T>) -> R?): R? = try {
    suspendCancellableCoroutine { continuation -> addOnCompleteListener { task -> continuation.resume(read(task)) } }
} catch (
    // Whatever Play services throws while the task runs means the same: no push now.
    @Suppress("TooGenericExceptionCaught") e: Exception,
) {
    if (e is CancellationException) throw e
    null
}
