package dev.whsp.di

import androidx.lifecycle.SavedStateHandle
import dev.whsp.client.AccountClient
import dev.whsp.client.RelayClient
import dev.whsp.client.ServerUrl
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.Licences
import dev.whsp.data.SecretStore
import dev.whsp.ui.about.AboutViewModel
import dev.whsp.ui.account.DeleteAccountViewModel
import dev.whsp.ui.inbox.InboxViewModel
import dev.whsp.ui.licence.LicenceViewModel
import dev.whsp.ui.message.MessageViewModel
import dev.whsp.ui.recovery.RecoveryKeyViewModel
import dev.whsp.ui.settings.SettingsViewModel
import dev.whsp.ui.signin.SignInViewModel
import dev.whsp.ui.signup.SignUpViewModel
import dev.whsp.ui.topic.TopicViewModel
import dev.whsp.ui.topics.TopicsViewModel
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.parameter.parametersOf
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
        // Building each ViewModel is the check: a definition that can't fill its constructor throws here, not on the screen.
        assertNotNull(koin.get<SignInViewModel>())
        assertNotNull(koin.get<SignUpViewModel>())
        assertNotNull(koin.get<RecoveryKeyViewModel>())
        assertNotNull(koin.get<InboxViewModel>())
        assertNotNull(koin.get<MessageViewModel> { parametersOf("id", SavedStateHandle()) })
        assertNotNull(koin.get<SettingsViewModel>())
        assertNotNull(koin.get<AboutViewModel>())
        assertNotNull(koin.get<LicenceViewModel> { parametersOf("id") })
        assertNotNull(koin.get<DeleteAccountViewModel>())
        assertNotNull(koin.get<TopicsViewModel> { parametersOf(false, SavedStateHandle()) })
        assertNotNull(koin.get<TopicViewModel> { parametersOf("id", SavedStateHandle()) })
    }
}
