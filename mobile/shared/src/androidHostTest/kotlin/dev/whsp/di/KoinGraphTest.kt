package dev.whsp.di

import dev.whsp.client.AccountClient
import dev.whsp.client.RelayClient
import dev.whsp.client.ServerUrl
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.Licences
import dev.whsp.data.SecretStore
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.koinApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertNotNull

/** The app's graph resolves, platform module included, the way WhspApplication starts it. */
@RunWith(RobolectricTestRunner::class)
class KoinGraphTest {
    @Test
    fun `the app's graph gives everything the screens ask for`() {
        val koin = koinApplication {
            androidContext(RuntimeEnvironment.getApplication())
            modules(whspModules(AppConfig(ServerUrl.parse("https://example.com"), "0.1.0", "abc123")) { "{}" })
        }.koin
        assertNotNull(koin.get<AccountClient>())
        assertNotNull(koin.get<RelayClient>())
        assertNotNull(koin.get<SecretStore>())
        assertNotNull(koin.get<AppSettings>())
        assertNotNull(koin.get<Licences>())
    }
}
