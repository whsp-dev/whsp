package dev.whsp.di

import dev.whsp.client.AccountClient
import dev.whsp.client.RelayClient
import dev.whsp.client.whspHttpClient
import dev.whsp.core.WhspClient
import dev.whsp.data.AccountDevices
import dev.whsp.data.AccountFeed
import dev.whsp.data.AccountSession
import dev.whsp.data.AccountTopics
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.AppUpdate
import dev.whsp.data.ClientFeed
import dev.whsp.data.Devices
import dev.whsp.data.InboxSource
import dev.whsp.data.InboxSync
import dev.whsp.data.InboxVisibility
import dev.whsp.data.LicenceSource
import dev.whsp.data.Licences
import dev.whsp.data.MessageCache
import dev.whsp.data.Plan
import dev.whsp.data.ServerClock
import dev.whsp.data.ServerPlan
import dev.whsp.data.Session
import dev.whsp.data.SqlMessageCache
import dev.whsp.data.Topics
import dev.whsp.data.WakeUps
import dev.whsp.data.clientPlatform
import dev.whsp.data.reportServerTime
import dev.whsp.data.reportUpdateRequired
import dev.whsp.ui.about.AboutViewModel
import dev.whsp.ui.account.DeleteAccountViewModel
import dev.whsp.ui.app.OpenRequests
import dev.whsp.ui.changes.ChangesViewModel
import dev.whsp.ui.changes.WhatsNew
import dev.whsp.ui.common.DeletedHere
import dev.whsp.ui.devices.DevicesViewModel
import dev.whsp.ui.inbox.InboxViewModel
import dev.whsp.ui.licence.LicenceViewModel
import dev.whsp.ui.message.MessageHandoff
import dev.whsp.ui.message.MessageViewModel
import dev.whsp.ui.recovery.RecoveryKeyViewModel
import dev.whsp.ui.settings.SettingsViewModel
import dev.whsp.ui.signin.SignInViewModel
import dev.whsp.ui.signup.SignUpViewModel
import dev.whsp.ui.topic.TopicViewModel
import dev.whsp.ui.topics.TopicsViewModel
import dev.whsp.ui.update.UpdateViewModel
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
    single { Licences(get()) }
    // Work that outlives a screen (restoring the session at launch), for as long as the process runs.
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    // The server's time, measured from every answer's Date: messages expire by it, offline too (docs/PROTOCOL.md §3, Sync).
    single { ServerClock() }
    // A refusal for being too old, on any request, opens the Update screen (design/force-update.md); asked for late, as it needs
    // the session, which needs this client.
    single { whspHttpClient(WhspClient(clientPlatform, config.version)).reportServerTime(get()).reportUpdateRequired { get() } }
    single { AccountClient(get(), config.server) }
    single { RelayClient(get(), config.server) }
    single<MessageCache> { SqlMessageCache(get(), now = get<ServerClock>()::now) }
    // Signing out (or deleting the account) deletes the cache with the keys.
    single { AccountSession(get(), get(), get(), get(), forgetCache = { get<MessageCache>().destroy() }) }
    single<AccountFeed> { ClientFeed(get(), get()) }
    single { AppUpdate(get(), config.version, get(), mark = get()) }
    single {
        InboxSync(
            get(),
            get(),
            get(),
            get(),
            clock = get(),
            updateRequired = { get<AppUpdate>().refused(null) },
            // A topic that left the account is gone only if a fresh vault still holds it; a cache started over lists them again.
            topicsSuspected = { get<Topics>().topicsSuspected(it) },
            startedOver = { get<Topics>().checkTopics(always = true) },
        )
    }
    single<InboxSource> { get<InboxSync>() }
    single<Session> { get<AccountSession>() }
    single { AppSettings(get()) }
    // Made as the app starts, before any sign-in, so it can tell a phone new to whsp from one that came before the change log.
    single(createdAtStart = true) { WhatsNew(get()) }
    // The scope: the paused topics follow the session, cleared as it locks and listed anew as it unlocks.
    single<Topics> { AccountTopics(get(), get(), get(), get()) }
    single { OpenRequests() }
    single { MessageHandoff() }
    single { DeletedHere() }
    single { WakeUps() }
    // The scope: the device list follows the session too, listed as it unlocks so Settings opens with its count.
    single<Devices>(createdAtStart = true) { AccountDevices(get(), get(), get(), get(), get()) }
    // The scope: the plan follows the session, read as it unlocks so Settings opens with it, forgotten as it locks.
    single<Plan>(createdAtStart = true) { ServerPlan(get(), get(), get()) }
    single { InboxVisibility() }
    // viewModelOf asks the graph for every constructor parameter, defaults too: a ViewModel that has one is built by hand.
    viewModel { SignInViewModel(get()) }
    viewModel { SignUpViewModel(get(), get()) }
    viewModelOf(::RecoveryKeyViewModel)
    viewModel { InboxViewModel(get(), get(), get(), wakeUps = get(), handoff = get()) }
    viewModel { (id: String) -> MessageViewModel(id, get(), get(), handoff = get(), savedState = get()) }
    viewModel { SettingsViewModel(get(), get(), get(), get(), get(), get(), get()) }
    viewModel { DevicesViewModel(get(), get()) }
    viewModel { AboutViewModel(get(), get()) }
    viewModel { ChangesViewModel(get()) }
    viewModel { (id: String) -> LicenceViewModel(id, get()) }
    viewModel { DeleteAccountViewModel(get(), get()) }
    viewModel { (startAdding: Boolean) -> TopicsViewModel(get(), get(), config.server.http.substringAfter("://"), startAdding) }
    viewModel { (id: String) -> TopicViewModel(id, get(), get(), get()) }
    viewModel { UpdateViewModel(get(), get(), config) }
}

/**
 * What this platform provides: the [dev.whsp.data.SecretStore] over its keystore, its [dev.whsp.data.Preferences], and the SQLite
 * driver for the ciphertext cache.
 */
expect val platformModule: Module

/** Every module the app starts with; [licences] is the list the app's build wrote, for About. */
fun whspModules(config: AppConfig, licences: LicenceSource): List<Module> = listOf(appModule(config, licences), platformModule)
