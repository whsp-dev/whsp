package dev.whsp.di

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import dev.whsp.cache.CacheDb
import dev.whsp.data.KeystoreSecretStore
import dev.whsp.data.Preferences
import dev.whsp.data.SecretStore
import dev.whsp.data.SharedPreferencesStore
import dev.whsp.data.StoreUpdater
import dev.whsp.data.UpdateMark
import dev.whsp.data.Updater
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual val platformModule: Module = module {
    single<SecretStore> { KeystoreSecretStore(androidContext()) }
    single<Preferences> { SharedPreferencesStore(androidContext()) }
    single<SqlDriver> { AndroidSqliteDriver(CacheDb.Schema, androidContext(), CACHE_FILE) }
    single<Updater> { StoreUpdater(androidContext()) }
    single { UpdateMark.None }
}

/** The ciphertext cache's database, in the app's own databases folder, which no backup takes (backup_rules.xml). */
private const val CACHE_FILE = "whsp-cache.db"
