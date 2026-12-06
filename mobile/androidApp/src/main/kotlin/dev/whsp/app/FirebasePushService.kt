package dev.whsp.app

import android.content.Context
import android.os.Build
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import dev.whsp.core.DeviceRegistration
import dev.whsp.data.PushService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * [PushService] on FCM. A build without Firebase's settings (build.gradle.kts) has no Firebase app, so no token.
 *
 * FCM registration tokens, which the server sends to (docs/PROTOCOL.md §4, Push). firebase-messaging 25.1 deprecated them for
 * installation ids (`register()`, `onRegistered`), which the server doesn't take yet (PLAN.md): until it does, the token calls stay.
 */
@Suppress("DEPRECATION")
class FirebasePushService(private val context: Context) : PushService {
    override val platform: String = DeviceRegistration.PLATFORM_ANDROID

    override val deviceName: String = Build.MODEL

    override suspend fun token(): String? = messaging()?.token?.awaitOrNull()

    override suspend fun deleteToken() {
        messaging()?.deleteToken()?.awaitOrNull()
    }

    private fun messaging(): FirebaseMessaging? = if (FirebaseApp.getApps(context).isEmpty()) null else FirebaseMessaging.getInstance()
}

/** The task's result, or null when it failed (no Google Play services, no connection): push simply isn't there then. */
private suspend fun <T> Task<T>.awaitOrNull(): T? = try {
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task -> continuation.resume(if (task.isSuccessful) task.result else null) }
    }
} catch (
    // Whatever Play services throws while the task runs means the same: no token now.
    @Suppress("TooGenericExceptionCaught") e: Exception,
) {
    if (e is CancellationException) throw e
    null
}
