package dev.whsp.server

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import dev.whsp.server.db.WhspDb

/**
 * An open database and the driver behind it (closed with the server). Every connection the driver opens has SQLite's `foreign_keys`
 * on (`foreignKeyConstraints`, which sets the pragma per connection): without it the schema's `ON DELETE CASCADE` do nothing.
 */
class WhspDatabase(val driver: SqlDriver) {
    val db: WhspDb = WhspDb(driver)
    val q get() = db.whspDbQueries

    fun close() = driver.close()

    companion object {
        /** Opens (and on first run creates) `whsp.db` in [dataDir], with foreign keys enforced. */
        fun open(dataDir: String, name: String = "whsp.db"): WhspDatabase = WhspDatabase(
            NativeSqliteDriver(
                schema = WhspDb.Schema,
                name = name,
                onConfiguration = { config ->
                    config.copy(extendedConfig = config.extendedConfig.copy(basePath = dataDir, foreignKeyConstraints = true))
                },
            ),
        )

        /**
         * A private in-memory database. The native driver shares in-memory databases by name, so every call needs its own
         * [name]; tests pass a unique one and close it when done.
         */
        fun inMemory(name: String = "whsp-mem-" + ServerCrypto.randomId(8)): WhspDatabase = WhspDatabase(
            NativeSqliteDriver(
                schema = WhspDb.Schema,
                name = name,
                onConfiguration = { config ->
                    config.copy(inMemory = true, extendedConfig = config.extendedConfig.copy(foreignKeyConstraints = true))
                },
            ),
        )
    }
}
