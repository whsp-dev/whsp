package dev.whsp.di

import dev.whsp.client.AccountClient
import dev.whsp.client.RelayClient
import dev.whsp.client.whspHttpClient
import dev.whsp.data.AccountSession
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.LicenceSource
import dev.whsp.data.Session
import dev.whsp.ui.about.AboutViewModel
import dev.whsp.ui.account.DeleteAccountViewModel
import dev.whsp.ui.home.HomeViewModel
import dev.whsp.ui.recovery.RecoveryKeyViewModel
import dev.whsp.ui.settings.SettingsViewModel
import dev.whsp.ui.signin.SignInViewModel
import dev.whsp.ui.signup.SignUpViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/**
 * The app's graph (docs/MOBILE.md, decision 11): the API client on the platform's engine, the repositories built on it, each
 * taking what it needs in its constructor, and the screens' ViewModels. [platformModule] adds what each platform does its own way.
 */
fun appModule(config: AppConfig, licences: LicenceSource): Module = module {
    single { config }
    single { licences }
    // Work that outlives a screen (restoring the session at launch), for as long as the process runs.
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single { whspHttpClient() }
    single { AccountClient(get(), config.server) }
    single { RelayClient(get(), config.server) }
    single { AccountSession(get(), get(), get(), get()) }
    single<Session> { get<AccountSession>() }
    single { AppSettings(get()) }
    viewModelOf(::SignInViewModel)
    viewModelOf(::SignUpViewModel)
    viewModelOf(::RecoveryKeyViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::SettingsViewModel)
    viewModel { AboutViewModel(get(), get()) }
    viewModelOf(::DeleteAccountViewModel)
}

/** What this platform provides: the [dev.whsp.data.SecretStore] over its keystore, and its [dev.whsp.data.Preferences]. */
expect val platformModule: Module

/** Every module the app starts with; [licences] is the list the app's build wrote, for About. */
fun whspModules(config: AppConfig, licences: LicenceSource): List<Module> = listOf(appModule(config, licences), platformModule)
