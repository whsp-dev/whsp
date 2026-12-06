@file:Suppress("ktlint:standard:function-naming", "FunctionNaming") // MainViewController names what it returns, as Swift reads it.

package dev.whsp.ios

import androidx.compose.ui.window.ComposeUIViewController
import co.touchlab.kermit.Severity
import dev.whsp.client.ServerUrl
import dev.whsp.client.WhspLog
import dev.whsp.data.AppConfig
import dev.whsp.data.KeychainSecretStore
import dev.whsp.data.LicenceSource
import dev.whsp.di.whspModules
import dev.whsp.ui.app.WhspApp
import dev.whsp.ui.resources.Res
import org.koin.core.context.startKoin
import platform.UIKit.UIViewController

/*
 * What the iPhone app (mobile/iosApp) calls from Swift, as WhspShared's EntryKt: Swift can't call Koin's reified get<T>(), so
 * anything it needs from the graph is exposed here.
 */

/**
 * Starts the app's graph (dev.whsp.di) once per process, before the first [MainViewController]: what the build says ([server],
 * [version], [buildId], from the app's Info.plist) and the licences this module's build listed. Logs go to the unified log,
 * redacted (docs/MOBILE.md, Logging): from Debug in a [debug] build, else only warnings and errors.
 */
fun startWhsp(server: String, version: String, buildId: String, debug: Boolean) {
    WhspLog.start(if (debug) Severity.Debug else Severity.Warn)
    // Keychain items can outlive the app (docs/IOS.md §2.2): a fresh install never finds an old session.
    KeychainSecretStore.forgetAfterInstall()
    val config = AppConfig(ServerUrl.parse(server), version, buildId)
    // Written by the AboutLibraries plugin on each build (mobile/shared/build.gradle.kts) into the framework's resources.
    val licences = LicenceSource { Res.readBytes(LICENCES).decodeToString() }
    startKoin { modules(whspModules(config, licences)) }
}

/**
 * The app's one screen, for the Swift app to make its window's root: the root decides the status bar, which follows the theme the
 * app shows ([StatusBar]).
 */
fun MainViewController(): UIViewController = StatusBarHost(ComposeUIViewController { WhspApp() })

private const val LICENCES = "files/aboutlibraries.json"
