package dev.whsp.di

import dev.whsp.data.ApnsPushService
import dev.whsp.data.IosNotifier
import dev.whsp.data.NotificationTaps
import dev.whsp.data.Notifier
import dev.whsp.data.PushRegistrar
import dev.whsp.data.PushService
import dev.whsp.data.PushWake
import dev.whsp.data.ServerClock
import dev.whsp.push.PushKeyStore
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Push on iOS (docs/IOS.md §2.4), the twin of the Android app's `pushModule`: APNs, the notifications the app posts and takes
 * down, their taps, and the registration, which starts with the app. [apnsEnvironment] is what the build's Info.plist says.
 */
fun pushModule(apnsEnvironment: String?): Module = module {
    single { PushKeyStore() }
    single { ApnsPushService(get(), apnsEnvironment) }
    single<PushService> { get<ApnsPushService>() }
    single<Notifier> { IosNotifier(get<ServerClock>()::now) }
    single { NotificationTaps(get(), get(), get(), get(), get()) }
    single(createdAtStart = true) { PushRegistrar(get(), get(), get(), get(), get(), wakeUps = get()) }
    // No push wakes the app on iOS, so nothing calls wake(), and the extension shows every push, so nothing live is posted either:
    // this takes notifications down as their messages are read or go.
    single(createdAtStart = true) { PushWake(get(), get(), get(), get(), get(), notifiesLive = false) }
}
