package dev.whsp.app

import android.app.Application
import dev.whsp.client.ServerUrl
import dev.whsp.data.AppConfig
import dev.whsp.data.LicenceSource
import dev.whsp.di.whspModules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/** Starts the app's graph (dev.whsp.di) once per process, with what the build says and the licences it listed. */
class WhspApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val config = AppConfig(ServerUrl.parse(BuildConfig.WHSP_SERVER), BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID)
        // Written by the AboutLibraries plugin on each build (build.gradle.kts).
        val licences = LicenceSource {
            withContext(Dispatchers.IO) { resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() } }
        }
        startKoin {
            androidContext(this@WhspApplication)
            modules(whspModules(config, licences) + pushModule)
        }
    }
}
