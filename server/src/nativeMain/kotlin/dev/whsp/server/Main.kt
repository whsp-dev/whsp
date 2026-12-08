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
    log.i { "data ${config.dataDir}/whsp.db, sign-up ${if (config.allowSignup) "open" else "closed"}, webhooks ${if (config.allowWebhooks) "on" else "off"}" }
    config.webDir?.let { log.i { "web $it" } }
    val android = config.fcm?.let { "through FCM, project ${it.projectId}" } ?: "off"
    val iphones = config.apns?.let { "through APNs, topic ${it.topic}" } ?: "off"
    log.i { "push to browsers on; to Android phones $android; to iPhones $iphones" }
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
 * `whsp-server --check-push`: checks each push service that is set up and says whether it worked. With `WHSP_FCM_CREDENTIALS` it
 * gets an FCM access token, which proves the key signs and Google takes it. With the `WHSP_APNS_` settings it signs a provider
 * token and asks APNs to push to a device token no phone has: Apple refusing only that token proves it takes the key, the key id
 * and the team. It prints no key, JWT or token. Gives the exit status: 0 when every one set up worked.
 */
private fun checkPush(config: ServerConfig, log: Logger): Int {
    val fcm = config.fcm
    val apns = config.apns
    if (fcm == null && apns == null) {
        log.e { "push is off: set WHSP_FCM_CREDENTIALS to a service account's JSON file, or the four WHSP_APNS_ settings" }
        return 1
    }
    val http = httpClient { install(HttpTimeout) { requestTimeoutMillis = CHECK_TIMEOUT_MS } }
    try {
        val fcmWorks = fcm == null || check(log, "FCM", "got an access token for project ${fcm.projectId}") {
            GoogleAuth(fcm.account, http).accessToken()
            null
        }
        val apnsWorks = apns == null || check(log, "APNs", "Apple takes the provider token for topic ${apns.topic}") {
            ApnsSender(apns.topic, ApnsProviderToken(apns), http).check()
        }
        return if (fcmWorks && apnsWorks) 0 else 1
    } finally {
        http.close()
    }
}

/** Runs one push service's [probe], which gives what's wrong or null, and logs [worked] or why not: true when it worked. */
private fun check(log: Logger, service: String, worked: String, probe: suspend () -> String?): Boolean {
    val wrong = try {
        runBlocking { probe() }
    } catch (e: GoogleAuthException) {
        "no access token: ${e.message}"
    } catch (e: CancellationException) {
        throw e
    } catch (
        // Unreachable or timed out: each engine throws its own type, whose message may quote the request; the class says enough.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        "no answer (${e::class.simpleName})"
    }
    if (wrong == null) log.i { "push: $service: $worked" } else log.e { "push: $service: $wrong" }
    return wrong == null
}

private const val CHECK_PUSH = "--check-push"
private const val CHECK_TIMEOUT_MS = 15_000L
