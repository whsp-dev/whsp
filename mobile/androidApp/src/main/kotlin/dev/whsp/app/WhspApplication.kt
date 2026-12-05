package dev.whsp.app

import android.app.Application
import dev.whsp.client.ServerUrl
import dev.whsp.data.AppConfig
import dev.whsp.di.whspModules
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/** Starts the app's graph (dev.whsp.di) once per process, with what the build says. */
class WhspApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val config = AppConfig(ServerUrl.parse(BuildConfig.WHSP_SERVER), BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID)
        startKoin {
            androidContext(this@WhspApplication)
            modules(whspModules(config))
        }
    }
}
