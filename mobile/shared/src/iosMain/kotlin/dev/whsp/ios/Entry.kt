@file:Suppress("ktlint:standard:function-naming", "FunctionNaming") // MainViewController names what it returns, as Swift reads it.

package dev.whsp.ios

import androidx.compose.ui.window.ComposeUIViewController
import co.touchlab.kermit.Severity
import dev.whsp.client.LogTag
import dev.whsp.client.ServerUrl
import dev.whsp.client.WhspLog
import dev.whsp.data.ApnsPushService
import dev.whsp.data.AppConfig
import dev.whsp.data.KeychainSecretStore
import dev.whsp.data.LicenceSource
import dev.whsp.data.NotificationDelegate
import dev.whsp.data.NotificationTaps
import dev.whsp.data.PushRegistrar
import dev.whsp.di.pushModule
import dev.whsp.di.whspModules
import dev.whsp.ui.app.WhspApp
import dev.whsp.ui.components.platform.MacScale
import dev.whsp.ui.components.platform.watchNotificationSettings
import dev.whsp.ui.resources.Res
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.context.startKoin
import org.koin.mp.KoinPlatform
import platform.Foundation.NSData
import platform.UIKit.UIViewController
import platform.UserNotifications.UNUserNotificationCenter

/*
 * What the iPhone app (mobile/iosApp) calls from Swift, as WhspShared's EntryKt: Swift can't call Koin's reified get<T>(), so
 * anything it needs from the graph is exposed here.
 */

/**
 * Starts the app's graph (dev.whsp.di) once per process, before the first [MainViewController]: what the build says ([server],
 * [version], [buildId] and [apnsEnvironment], from the app's Info.plist) and the licences this module's build listed. Logs go to
 * the unified log, redacted (docs/MOBILE.md, Logging): from Debug in a [debug] build, else only warnings and errors. The
 * notification centre gets its delegate here, before the app finishes launching, so the tap that started the app is heard.
 */
fun startWhsp(server: String, version: String, buildId: String, apnsEnvironment: String?, debug: Boolean) {
    WhspLog.start(if (debug) Severity.Debug else Severity.Warn)
    // Keychain items can outlive the app, and an earlier build kept the session where the extension can't read it (docs/IOS.md §2.2).
    KeychainSecretStore.prepare()
    val config = AppConfig(ServerUrl.parse(server), version, buildId)
    // Written by the AboutLibraries plugin on each build (mobile/shared/build.gradle.kts) into the framework's resources.
    val licences = LicenceSource { Res.readBytes(LICENCES).decodeToString() }
    val koin = startKoin { modules(whspModules(config, licences) + pushModule(apnsEnvironment)) }.koin
    notifications = NotificationDelegate(koin.get<NotificationTaps>()).also { UNUserNotificationCenter.currentNotificationCenter().delegate = it }
    // Settings shows whether notifications are allowed without waiting for iOS to answer.
    watchNotificationSettings()
}

// The notification centre keeps its delegate weakly: kept here for as long as the process runs.
private var notifications: NotificationDelegate? = null

/**
 * The system registered this install for remote notifications (the app delegate's
 * `didRegisterForRemoteNotificationsWithDeviceToken`): its device [token] answers a registration that waits for it, and is
 * registered with the server when it's new.
 */
fun pushTokenReceived(token: NSData) {
    val koin = KoinPlatform.getKoin()
    val address = koin.get<ApnsPushService>().tokenReceived(token)
    koin.get<CoroutineScope>().launch { koin.get<PushRegistrar>().addressSeen(address) }
}

/** The system couldn't register this install (`didFailToRegisterForRemoteNotificationsWithError`): it gets no pushes for now. */
fun pushRegistrationFailed(reason: String) {
    pushLog.w { "registering for remote notifications failed: $reason" }
    KoinPlatform.getKoin().get<ApnsPushService>().registrationFailed()
}

/**
 * The app's one screen, for the Swift app to make its window's root: the root decides the status bar, which follows the theme the
 * app shows ([StatusBar]). On a Mac, everything is drawn larger ([MacScale]).
 */
fun MainViewController(): UIViewController = StatusBarHost(ComposeUIViewController { MacScale { WhspApp() } })

private val pushLog = WhspLog.logger(LogTag.PUSH)

private const val LICENCES = "files/aboutlibraries.json"
