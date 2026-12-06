package dev.whsp.app

import android.content.Context
import android.content.Intent
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.data.AndroidNotifier
import dev.whsp.data.Notifier
import dev.whsp.data.PushRegistrar
import dev.whsp.data.PushService
import dev.whsp.data.PushWake
import dev.whsp.data.ServerClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

/** Push on Android (docs/MOBILE.md, A6): FCM, the notifications it leads to, and the registration, which starts with the app. */
val pushModule: Module = module {
    single<PushService> { FirebasePushService(androidContext()) }
    single {
        AndroidNotifier(androidContext(), R.drawable.ic_notification, get<ServerClock>()::now) { id -> openMessage(androidContext(), id) }
    single {
        AndroidNotifier(androidContext(), R.drawable.ic_notification, get<ServerClock>()::now) { id -> openMessage(androidContext(), id) }
    } bind Notifier::class
    single(createdAtStart = true) { PushRegistrar(get(), get(), get(), get(), get(), wakeUps = get()) }
    single(createdAtStart = true) { PushWake(get(), get(), get(), get()) }
}

/** The app, opening message [id]: a notification's tap. */
fun openMessage(context: Context, id: String): Intent = Intent(context, MainActivity::class.java)
    .setAction(ACTION_OPEN_MESSAGE)
    .putExtra(EXTRA_MESSAGE_ID, id)
    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

const val ACTION_OPEN_MESSAGE = "dev.whsp.app.OPEN_MESSAGE"
const val EXTRA_MESSAGE_ID = "message_id"

private val pushLog = WhspLog.logger(LogTag.PUSH)

/** Refreshes [notifier]'s notification channels on [scope], logging non-cancellation failures under [LogTag.PUSH]. */
internal fun refreshChannelsIn(scope: CoroutineScope, notifier: AndroidNotifier): Job = scope.launch {
    try {
        notifier.refreshChannels()
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Keep the process and broadcast receiver alive if resource resolution fails unexpectedly.
        @Suppress("TooGenericExceptionCaught")
        e: Exception,
    ) {
        pushLog.w(e) { "refreshing notification channels failed" }
    }
}
