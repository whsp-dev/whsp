package dev.whsp.di

import dev.whsp.data.KeystoreSecretStore
import dev.whsp.data.Preferences
import dev.whsp.data.SecretStore
import dev.whsp.data.SharedPreferencesStore
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual val platformModule: Module = module {
    single<SecretStore> { KeystoreSecretStore(androidContext()) }
    single<Preferences> { SharedPreferencesStore(androidContext()) }
}
