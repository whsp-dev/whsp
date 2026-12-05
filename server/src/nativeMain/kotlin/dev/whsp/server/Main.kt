package dev.whsp.server

import co.touchlab.kermit.Logger
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import kotlinx.cinterop.convert
import platform.posix.mkdir

/** `0700`: the database holds account verifiers and sessions, for the server's user only. */
private const val DATA_DIR_MODE: UInt = 0x1C0u

fun main(args: Array<String>) {
    configureLogging()
    val log = Logger.withTag("server")
    val config = try {
        ServerConfig.fromEnvironment(args)
    } catch (e: IllegalArgumentException) {
        log.e { e.message.orEmpty() }
        return
    }
    mkdir(config.dataDir, DATA_DIR_MODE.convert()) // already there is fine
    val database = WhspDatabase.open(config.dataDir)
    val services = WhspServices(config, database)

    log.i { "listening on http://${config.host}:${config.port}" }
    log.i { "data ${config.dataDir}/whsp.db, sign-up ${if (config.allowSignup) "open" else "closed"}" }
    config.webDir?.let { log.i { "web $it" } }
    try {
        whspServer(services, runReaper = true).start(wait = true)
    } finally {
        database.close()
    }
}

/**
 * The server on [WhspServices.config]'s host and port. It binds with address reuse: the connections a stopped server closed wait in
 * TIME_WAIT (about 30 s on macOS), and without it a restart on the same port fails with `EADDRINUSE` until they're gone.
 */
fun whspServer(services: WhspServices, runReaper: Boolean = false): EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration> =
    embeddedServer(CIO, configure = {
        connector {
            host = services.config.host
            port = services.config.port
        }
        reuseAddress = true
    }) { whspModule(services, runReaper) }
