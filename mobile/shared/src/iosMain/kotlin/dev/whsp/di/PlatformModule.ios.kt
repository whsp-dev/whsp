package dev.whsp.di

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import dev.whsp.cache.CacheDb
import dev.whsp.data.AppStoreUpdater
import dev.whsp.data.KeychainSecretStore
import dev.whsp.data.KeychainUpdateMark
import dev.whsp.data.Preferences
import dev.whsp.data.SecretStore
import dev.whsp.data.UpdateMark
import dev.whsp.data.Updater
import dev.whsp.data.UserDefaultsPreferences
import org.koin.core.module.Module
import org.koin.dsl.module

actual val platformModule: Module = module {
    single<SecretStore> { KeychainSecretStore() }
    single<Preferences> { UserDefaultsPreferences() }
    single<SqlDriver> { NativeSqliteDriver(CacheDb.Schema, CACHE_FILE) }
    single<Updater> { AppStoreUpdater() }
    single<UpdateMark> { KeychainUpdateMark() }
}

private const val CACHE_FILE = "whsp-cache.db"
