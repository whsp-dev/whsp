package dev.whsp.server

import co.touchlab.kermit.Logger
import io.ktor.client.plugins.HttpTimeout
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import kotlinx.cinterop.convert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import platform.posix.mkdir
import kotlin.system.exitProcess

/** `0700`: the database holds account verifiers and sessions, for the server's user only. */
private const val DATA_DIR_MODE: UInt = 0x1C0u

fun main(args: Array<String>) {
    configureLogging()
    val log = Logger.withTag("server")
    val config = try {
        ServerConfig.fromEnvironment(args)
    } catch (e: IllegalArgumentException) {
        log.e { e.message.orEmpty() }
        if (CHECK_PUSH in args) exitProcess(1)
        return
    }
    if (CHECK_PUSH in args) exitProcess(checkPush(config, log))
    mkdir(config.dataDir, DATA_DIR_MODE.convert()) // already there is fine
    val database = WhspDatabase.open(config.dataDir)
    val services = WhspServices(config, database)

    log.i { "listening on http://${config.host}:${config.port}" }
    log.i { "data ${config.dataDir}/whsp.db, sign-up ${if (config.allowSignup) "open" else "closed"}" }
    config.webDir?.let { log.i { "web $it" } }
    log.i { "push to browsers on; to phones ${config.fcm?.let { "through FCM, project ${it.projectId}" } ?: "off"}" }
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

/**
 * `whsp-server --check-push`: gets an FCM access token with `WHSP_FCM_CREDENTIALS`, which proves the key signs and Google takes it,
 * and says whether it worked. It prints no key, JWT or token. Gives the exit status.
 */
private fun checkPush(config: ServerConfig, log: Logger): Int {
    val fcm = config.fcm ?: run {
        log.e { "push is off: set WHSP_FCM_CREDENTIALS to a service account's JSON file" }
        return 1
    }
    val http = httpClient { install(HttpTimeout) { requestTimeoutMillis = CHECK_TIMEOUT_MS } }
    return try {
        runBlocking { GoogleAuth(fcm.account, http).accessToken() }
        log.i { "push: got an FCM access token for project ${fcm.projectId}" }
        0
    } catch (e: GoogleAuthException) {
        log.e { "push: no access token: ${e.message}" }
        1
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Unreachable or timed out: each engine throws its own type, whose message may quote the request; the class says enough.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        log.e { "push: no access token (${e::class.simpleName})" }
        1
    } finally {
        http.close()
    }
}

private const val CHECK_PUSH = "--check-push"
private const val CHECK_TIMEOUT_MS = 15_000L
