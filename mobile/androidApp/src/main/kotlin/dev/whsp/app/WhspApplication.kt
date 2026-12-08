package dev.whsp.app

import android.app.Application
import android.content.res.Configuration
import android.os.LocaleList
import co.touchlab.kermit.Severity
import dev.whsp.client.ServerUrl
import dev.whsp.client.WhspLog
import dev.whsp.data.AndroidNotifier
import dev.whsp.data.AppConfig
import dev.whsp.data.LicenceSource
import dev.whsp.di.whspModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/** Starts the app's graph (dev.whsp.di) once per process, with what the build says and the licences it listed. */
class WhspApplication : Application() {
    private var lastLocales: LocaleList? = null

    override fun onCreate() {
        super.onCreate()
        // To Logcat, redacted (docs/MOBILE.md, Logging): debug builds from Debug, release builds only warnings and errors.
        WhspLog.start(if (BuildConfig.DEBUG) Severity.Debug else Severity.Warn)
        // A debug build may claim an older version (-Pwhsp.claimVersion), to try Update whsp; a release build never does.
        val version = BuildConfig.WHSP_CLAIMED_VERSION.ifEmpty { BuildConfig.VERSION_NAME }
        val config = AppConfig(ServerUrl.parse(BuildConfig.WHSP_SERVER), version, BuildConfig.BUILD_ID)
        // Written by the AboutLibraries plugin on each build (build.gradle.kts).
        val licences = LicenceSource {
            withContext(Dispatchers.IO) { resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() } }
        }
        val koin = startKoin {
            androidContext(this@WhspApplication)
            modules(whspModules(config, licences) + pushModule)
        }.koin
        lastLocales = resources.configuration.locales
        refreshChannelsIn(koin.get<CoroutineScope>(), koin.get<AndroidNotifier>())
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.locales == lastLocales) return
        lastLocales = newConfig.locales
        val koin = org.koin.core.context.GlobalContext.get()
        refreshChannelsIn(koin.get<CoroutineScope>(), koin.get<AndroidNotifier>())
    }
}
